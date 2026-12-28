package app.crm.services;

import app.crm.modules.ModuleService;
import app.crm.entities.Record;
import app.crm.entities.Workflow;
import app.crm.events.RecordCreatedEvent;
import app.crm.events.RecordDeletedEvent;
import app.crm.events.RecordUpdatedEvent;
import app.crm.repositories.RecordRepository;
import app.crm.repositories.WorkflowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

// decide quali automazioni partono, WorkflowRunner le esegue. Ascolta a salvataggio confermato: un'automazione che fallisce
// non deve annullare quello che l'utente ha salvato, e su un salvataggio annullato non deve partire niente
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowEngine {

    private final WorkflowRepository workflowRepository;
    private final RecordRepository recordRepository;
    private final ConditionEvaluator conditionEvaluator;
    private final WorkflowRunner workflowRunner;
    private final ModuleService moduleService;

    // prima della conferma: le esecuzioni si scrivono insieme al record, così nessuna si perde se il programma si ferma
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onCreated(RecordCreatedEvent e) {
        if (!e.workflows()) return;
        dispatch(e.objectKey(), e.record(), new WorkflowJob(e.record().getId(), false, e.chain(), null, null),
                t -> "record.created".equals(t.get("type")));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onUpdated(RecordUpdatedEvent e) {
        if (!e.workflows()) return;
        // i valori di questa modifica, non quelli che il record ha adesso: può essere già cambiato di nuovo
        Record then = new Record();
        then.setStatus(e.afterStatus());
        then.setData(e.after());
        dispatch(e.objectKey(), then, new WorkflowJob(e.record().getId(), false, e.chain(), e.afterStatus(), changedValues(e)),
                t -> "record.updated".equals(t.get("type"))
                        || ("field.changed".equals(t.get("type")) && changed(e, t.get("field"))));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onDeleted(RecordDeletedEvent e) {
        if (!e.workflows()) return;
        dispatch(e.objectKey(), e.record(), new WorkflowJob(e.record().getId(), true, e.chain(), null, null),
                t -> "record.deleted".equals(t.get("type")));
    }

    private void dispatch(String objectKey, Record record, WorkflowJob job, Predicate<Map<String, Object>> starts) {
        WorkflowChain chain = job.chain();
        if (chain.depth() > WorkflowChain.MAX_DEPTH) {
            log.warn("Workflow chain stopped after {} steps on record {}", chain.depth(), job.recordId());
            return;
        }
        if (!moduleService.isTypeEnabled(objectKey)) return;
        // un'automazione scritta male non deve impedire di salvare
        try {
            for (Workflow wf : active()) {
                Map<String, Object> trigger = wf.getTrigger();
                Object wanted = trigger.get("objectKey");
                if ((wanted != null && !wanted.equals(objectKey)) || !starts.test(trigger)) continue;
                // sullo stesso record non riparte da sola, nemmeno passando per un'altra
                if (chain.contains(wf.getId(), job.recordId())) continue;
                if (conditionEvaluator.evaluate(wf.getConditions(), record)) workflowRunner.queue(wf, job);
            }
        } catch (RuntimeException e) {
            log.error("Workflows not started for record {}", job.recordId(), e);
        }
    }

    // lette una volta per transazione: una modifica di massa pubblica un evento per record
    @SuppressWarnings("unchecked")
    private List<Workflow> active() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return workflowRepository.findByIsActiveTrue();
        List<Workflow> known = (List<Workflow>) TransactionSynchronizationManager.getResource(this);
        if (known != null) return known;
        List<Workflow> read = workflowRepository.findByIsActiveTrue();
        TransactionSynchronizationManager.bindResource(this, read);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                TransactionSynchronizationManager.unbindResourceIfPossible(WorkflowEngine.this);
            }
        });
        return read;
    }

    private static Map<String, Object> changedValues(RecordUpdatedEvent e) {
        Map<String, Object> changed = new LinkedHashMap<>(e.after());
        changed.entrySet().removeIf(v -> ConditionEvaluator.sameValue(e.before().get(v.getKey()), v.getValue()));
        return changed;
    }

    // senza un campo indicato vale qualunque modifica. Il cambio di stato conta sempre
    private static boolean changed(RecordUpdatedEvent e, Object field) {
        if (field == null) return true;
        String key = String.valueOf(field);
        return !ConditionEvaluator.sameValue(e.before() != null ? e.before().get(key) : null, e.after() != null ? e.after().get(key) : null)
                || !Objects.equals(e.beforeStatus(), e.afterStatus());
    }

    /** Un giro di un workflow a orario. Quando tocca a lui lo decide WorkflowScheduler. */
    public void runScheduled(Workflow wf) {
        workflowRunner.runScheduled(wf.getId());
    }

    /** Esecuzione manuale di un workflow su un record. */
    @Transactional
    public void runManual(UUID workflowId, UUID recordId) {
        Workflow wf = workflowRepository.findById(workflowId).filter(Workflow::isActive).orElse(null);
        Record record = recordId == null ? null : recordRepository.findByIdAndIsDeletedFalse(recordId).orElse(null);
        if (wf == null || (recordId != null && record == null) || !conditionEvaluator.evaluate(wf.getConditions(), record)) return;
        Object objectKey = record != null ? record.getObjectType().getKey() : wf.getTrigger().get("objectKey");
        if (objectKey != null && !moduleService.isTypeEnabled(objectKey.toString())) return;
        workflowRunner.queue(wf, new WorkflowJob(recordId, false, WorkflowChain.from(WriteOrigin.USER), null, null));
    }
}
