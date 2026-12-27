package app.crm.services;

import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.entities.Workflow;
import app.crm.entities.WorkflowRun;
import app.crm.entities.WorkflowRunStatus;
import app.crm.i18n.Messages;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordRepository;
import app.crm.repositories.WorkflowRepository;
import app.crm.repositories.WorkflowRunRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

// esegue le automazioni, fuori dal salvataggio di chi le ha fatte partire. Riceve id e rilegge: fra l'evento e il suo turno il
// record può essere cambiato o sparito. Ogni azione ha la sua transazione, e lo stato dell'esecuzione resta scritto anche se
// un'azione torna indietro
@Slf4j
@Service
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
    // sempre una transazione nuova: con la coda piena si lavora nel thread di chi ha appena salvato, dove quella vecchia è già
    // chiusa ma ancora agganciata, e quello che si scrive lì andrebbe perso
    private final TransactionTemplate fresh;

    private final Set<UUID> passes = ConcurrentHashMap.newKeySet();

    public WorkflowRunner(WorkflowRepository workflowRepository, WorkflowRunRepository workflowRunRepository,
                          ObjectTypeRepository objectTypeRepository, RecordRepository recordRepository,
                          ConditionEvaluator conditionEvaluator, GraphWorkflowRunner graphWorkflowRunner,
                          WorkflowActionExecutor workflowActionExecutor, Messages messages,
                          PlatformTransactionManager transactions) {
        this.messages = messages;
        this.workflowRepository = workflowRepository;
        this.workflowRunRepository = workflowRunRepository;
        this.objectTypeRepository = objectTypeRepository;
        this.recordRepository = recordRepository;
        this.conditionEvaluator = conditionEvaluator;
        this.graphWorkflowRunner = graphWorkflowRunner;
        this.workflowActionExecutor = workflowActionExecutor;
        this.fresh = new TransactionTemplate(transactions);
        this.fresh.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Un'automazione su un record, o senza record se recordId è null. deleted: il record è atteso nel cestino. */
    @Async("workflowTaskExecutor")
    public void run(UUID workflowId, UUID recordId, boolean deleted, WorkflowChain chain) {
        Workflow wf = active(workflowId);
        if (wf == null) return;
        Record record = recordId == null ? null : read(recordId, deleted);
        if (recordId != null && record == null) return;
        if (!conditionEvaluator.evaluate(wf.getConditions(), record)) return;

        WorkflowRun run = start(wf, Map.of("recordId", recordId != null ? recordId.toString() : ""));
        List<Map<String, Object>> steps = new ArrayList<>();
        String error = null;
        try {
            perform(wf, record, chain, steps);
        } catch (RuntimeException e) {
            log.error("Workflow {} failed on record {}", workflowId, recordId, e);
            error = messages.describe(e);
        }
        finish(run, steps, error);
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
                UUID typeId = inNew(() -> objectTypeRepository.findByKey(String.valueOf(objectKey)).map(ObjectType::getId).orElse(null));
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
            page = inNew(() -> recordRepository.findPageAfter(typeId, after, Limit.of(PAGE)));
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
        return inNew(() -> workflowRepository.findById(id).filter(Workflow::isActive).orElse(null));
    }

    private Record read(UUID id, boolean deleted) {
        return inNew(() -> recordRepository.findWithTypeById(id).filter(r -> deleted || !r.isDeleted()).orElse(null));
    }

    private WorkflowRun start(Workflow wf, Map<String, Object> input) {
        WorkflowRun run = new WorkflowRun();
        run.setWorkflow(wf);
        run.setStatus(WorkflowRunStatus.RUNNING);
        run.setInput(input);
        run.setStartedAt(Instant.now());
        inNew(() -> workflowRunRepository.save(run));
        return run;
    }

    private void finish(WorkflowRun run, List<Map<String, Object>> steps, String error) {
        run.setStatus(error == null ? WorkflowRunStatus.SUCCESS : WorkflowRunStatus.FAILED);
        run.setSteps(steps);
        run.setError(error == null || error.length() <= MAX_ERROR ? error : error.substring(0, MAX_ERROR));
        run.setFinishedAt(Instant.now());
        inNew(() -> workflowRunRepository.save(run));
    }

    private <T> T inNew(Supplier<T> work) {
        return fresh.execute(status -> work.get());
    }
}
