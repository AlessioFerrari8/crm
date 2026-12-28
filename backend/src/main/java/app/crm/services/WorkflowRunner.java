package app.crm.services;

import app.crm.modules.ModuleService;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.entities.Workflow;
import app.crm.entities.WorkflowRun;
import app.crm.entities.WorkflowRunStatus;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordRepository;
import app.crm.repositories.WorkflowRepository;
import app.crm.repositories.WorkflowRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// esegue le automazioni, fuori dal salvataggio di chi le ha fatte partire. Riceve id e rilegge: fra l'evento e il suo turno il
// record può essere cambiato o sparito. Ogni azione ha la sua transazione, e lo stato dell'esecuzione resta scritto anche se
// un'azione torna indietro
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowRunner {

    static final int PAGE = 200;
    // quanti record di un giro a orario finiscono nel dettaglio dell'esecuzione: i contatori li contano tutti
    private static final int MAX_LOGGED = 100;
    // la lunghezza della colonna
    private static final int MAX_ERROR = 255;

    private final WorkflowRepository workflowRepository;
    private final WorkflowRunRepository workflowRunRepository;
    private final ObjectTypeRepository objectTypeRepository;
    private final RecordRepository recordRepository;
    private final ConditionEvaluator conditionEvaluator;
    private final GraphWorkflowRunner graphWorkflowRunner;
    private final WorkflowActionExecutor workflowActionExecutor;
    private final Messages messages;
    private final ModuleService moduleService;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;

    private final Set<UUID> passes = ConcurrentHashMap.newKeySet();
    // quello che è cominciato prima l'ha lasciato a metà il programma che c'era prima
    private final Instant startedUp = Instant.now();

    public record Queued(UUID runId) {
    }

    /** Un'automazione da eseguire quando la transazione di chi chiama sarà finita. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void queue(Workflow wf, WorkflowJob job) {
        WorkflowRun run = newRun(wf, WorkflowRunStatus.PENDING, Map.of("recordId", job.recordId() != null ? job.recordId().toString() : ""));
        run.setJob(job);
        workflowRunRepository.save(run);
        events.publishEvent(new Queued(run.getId()));
    }

    // quelle a metà non si rifanno: una mail potrebbe essere già partita
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void resume() {
        workflowRunRepository.failInterrupted(startedUp, Instant.now(),
                messages.text("WORKFLOW_INTERRUPTED", Map.of(), RequestLanguage.DEFAULT));
        workflowRunRepository.findPendingBefore(startedUp).forEach(id -> events.publishEvent(new Queued(id)));
    }

    @Async("workflowTaskExecutor")
    @TransactionalEventListener
    public void run(Queued queued) {
        WorkflowRun run = begin(queued.runId());
        if (run == null) return;
        Workflow wf = run.getWorkflow();
        WorkflowJob job = run.getJob();
        List<Map<String, Object>> steps = new ArrayList<>();
        String error = null;
        try {
            Record record = job.recordId() == null ? null : read(job.recordId(), job.deleted());
            if (job.recordId() != null && record == null) {
                workflowRunRepository.delete(run);
                return;
            }
            // spento mentre aspettava in coda, anche attraverso un riavvio
            String off = offType(wf, record);
            if (off != null) steps.add(Map.of("type", "run", "result", Map.of("skipped",
                    messages.text("WORKFLOW_TYPE_OFF", Map.of("type", off), RequestLanguage.DEFAULT))));
            else perform(wf, asItWas(record, job), job.chain(), steps);
        } catch (RuntimeException e) {
            log.error("Workflow {} failed on record {}", wf.getId(), job.recordId(), e);
            error = messages.describe(e);
        }
        finish(run, steps, error);
    }

    private String offType(Workflow wf, Record record) {
        Object objectKey = record != null ? record.getObjectType().getKey() : wf.getTrigger().get("objectKey");
        return objectKey == null || moduleService.isTypeEnabled(objectKey.toString()) ? null : objectKey.toString();
    }

    // null se è già partita, o se nel frattempo l'automazione è stata spenta
    private WorkflowRun begin(UUID runId) {
        return tx.execute(status -> {
            WorkflowRun run = workflowRunRepository.lockPending(runId).orElse(null);
            if (run == null) return null;
            if (!run.getWorkflow().isActive()) {
                workflowRunRepository.delete(run);
                return null;
            }
            run.setStatus(WorkflowRunStatus.RUNNING);
            run.setStartedAt(Instant.now());
            return run;
        });
    }

    // per le condizioni dentro il grafo. Le azioni rileggono comunque il record
    private static Record asItWas(Record record, WorkflowJob job) {
        if (record == null || job.changed() == null) return record;
        Map<String, Object> data = new LinkedHashMap<>(record.getData());
        data.putAll(job.changed());
        record.setData(data);
        record.setStatus(job.status());
        return record;
    }

    /** Un giro di un'automazione a orario: tutti i record del suo tipo, uno alla volta. */
    @Async("workflowTaskExecutor")
    public void runScheduled(UUID workflowId) {
        // un giro più lungo del suo intervallo: due insieme manderebbero due volte la stessa mail
        if (!passes.add(workflowId)) {
            log.warn("Workflow {} is still busy with its previous pass, skipped", workflowId);
            return;
        }
        try {
            pass(workflowId);
        } finally {
            passes.remove(workflowId);
        }
    }

    private void pass(UUID workflowId) {
        Workflow wf = active(workflowId);
        if (wf == null) return;
        Object objectKey = wf.getTrigger().get("objectKey");
        WorkflowRun run = start(wf, objectKey == null ? Map.of() : Map.of("objectKey", objectKey));
        Pass pass = new Pass(wf);
        try {
            if (objectKey == null) {
                pass.handle(null);
            } else {
                UUID typeId = tx.execute(status -> objectTypeRepository.findByKey(String.valueOf(objectKey)).map(ObjectType::getId).orElse(null));
                if (typeId != null) everyRecord(typeId, pass);
            }
        } catch (RuntimeException e) {
            log.error("Scheduled workflow {} stopped", workflowId, e);
            pass.error = messages.describe(e);
        }
        run.setCheckedRecords(pass.checked);
        run.setMatchedRecords(pass.matched);
        run.setFailedRecords(pass.failed);
        finish(run, pass.steps, pass.error);
    }

    // si riparte dall'ultimo id letto: con un numero di pagina, un record che cambia tipo o finisce nel cestino a metà giro ne
    // farebbe saltare un altro
    private void everyRecord(UUID typeId, Pass pass) {
        UUID last = new UUID(0, 0);
        List<Record> page;
        do {
            UUID after = last;
            page = tx.execute(status -> recordRepository.findPageAfter(typeId, after, Limit.of(PAGE)));
            for (Record record : page) pass.handle(record);
            if (!page.isEmpty()) last = page.getLast().getId();
        } while (page.size() == PAGE);
    }

    private final class Pass {

        private final Workflow workflow;
        private final List<Map<String, Object>> steps = new ArrayList<>();
        private int checked;
        private int matched;
        private int failed;
        private String error;

        private Pass(Workflow workflow) {
            this.workflow = workflow;
        }

        private void handle(Record listed) {
            if (listed != null) checked++;
            if (!conditionEvaluator.evaluate(workflow.getConditions(), listed)) return;
            List<Map<String, Object>> done = new ArrayList<>();
            try {
                // la pagina può essere vecchia di minuti
                Record record = listed == null ? null : read(listed.getId(), false);
                if (listed != null && (record == null || !conditionEvaluator.evaluate(workflow.getConditions(), record))) return;
                matched++;
                perform(workflow, record, WorkflowChain.from(WriteOrigin.SYSTEM), done);
            } catch (RuntimeException e) {
                failed++;
                log.warn("Scheduled workflow {} failed on record {}", workflow.getId(), listed == null ? null : listed.getId(), e);
                if (error == null) error = listed == null ? messages.describe(e) : listed.getTitle() + ": " + messages.describe(e);
            }
            if (listed == null) steps.addAll(done);
            else if (steps.size() < MAX_LOGGED) steps.add(Map.of("recordId", listed.getId().toString(), "steps", done));
        }
    }

    private void perform(Workflow wf, Record record, WorkflowChain chain, List<Map<String, Object>> steps) {
        WorkflowExecution execution = WorkflowExecution.of(wf.getId(), record == null ? null : record.getId(), chain);
        Map<String, Object> graph = wf.getGraph();
        if (graph != null && graph.get("nodes") instanceof List<?> nodes && !nodes.isEmpty()) {
            graphWorkflowRunner.run(graph, record, execution, steps);
        } else if (wf.getActions() != null) {
            for (Map<String, Object> action : wf.getActions()) {
                steps.add(Map.of("type", action.get("type"), "result", workflowActionExecutor.execute(action, record, execution)));
            }
        }
    }

    private Workflow active(UUID id) {
        return tx.execute(status -> workflowRepository.findById(id).filter(Workflow::isActive).orElse(null));
    }

    private Record read(UUID id, boolean deleted) {
        return tx.execute(status -> recordRepository.findWithTypeById(id).filter(r -> deleted || !r.isDeleted()).orElse(null));
    }

    private WorkflowRun start(Workflow wf, Map<String, Object> input) {
        return workflowRunRepository.save(newRun(wf, WorkflowRunStatus.RUNNING, input));
    }

    private static WorkflowRun newRun(Workflow wf, WorkflowRunStatus status, Map<String, Object> input) {
        WorkflowRun run = new WorkflowRun();
        run.setWorkflow(wf);
        run.setStatus(status);
        run.setInput(input);
        run.setStartedAt(Instant.now());
        return run;
    }

    private void finish(WorkflowRun run, List<Map<String, Object>> steps, String error) {
        run.setStatus(error == null ? WorkflowRunStatus.SUCCESS : WorkflowRunStatus.FAILED);
        run.setJob(null);
        run.setSteps(steps);
        run.setError(error == null || error.length() <= MAX_ERROR ? error : error.substring(0, MAX_ERROR));
        run.setFinishedAt(Instant.now());
        workflowRunRepository.save(run);
    }
}
