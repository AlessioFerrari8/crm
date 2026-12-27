package app.crm.services;

import app.crm.entities.Workflow;
import app.crm.events.RecordCreatedEvent;
import app.crm.events.RecordDeletedEvent;
import app.crm.events.RecordUpdatedEvent;
import app.crm.repositories.WorkflowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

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
    private final WorkflowRunner workflowRunner;

    @TransactionalEventListener
    public void onCreated(RecordCreatedEvent e) {
        if (!e.workflows()) return;
        dispatch(e.objectKey(), e.record().getId(), false, e.chain(), t -> "record.created".equals(t.get("type")));
    }

    @TransactionalEventListener
    public void onUpdated(RecordUpdatedEvent e) {
        if (!e.workflows()) return;
        dispatch(e.objectKey(), e.record().getId(), false, e.chain(), t -> "record.updated".equals(t.get("type"))
                || ("field.changed".equals(t.get("type")) && changed(e, t.get("field"))));
    }

    @TransactionalEventListener
    public void onDeleted(RecordDeletedEvent e) {
        if (!e.workflows()) return;
        dispatch(e.objectKey(), e.record().getId(), true, e.chain(), t -> "record.deleted".equals(t.get("type")));
    }

    private void dispatch(String objectKey, UUID recordId, boolean deleted, WorkflowChain chain, Predicate<Map<String, Object>> starts) {
        if (chain.depth() > WorkflowChain.MAX_DEPTH) {
            log.warn("Workflow chain stopped after {} steps on record {}", chain.depth(), recordId);
            return;
        }
        // il record è già salvato: da qui in poi un errore non deve arrivare a chi l'ha salvato
        try {
            for (Workflow wf : workflowRepository.findByIsActiveTrue()) {
                Map<String, Object> trigger = wf.getTrigger();
                Object wanted = trigger.get("objectKey");
                if ((wanted != null && !wanted.equals(objectKey)) || !starts.test(trigger)) continue;
                // sullo stesso record non riparte da sola, nemmeno passando per un'altra
                if (chain.contains(wf.getId(), recordId)) continue;
                workflowRunner.run(wf.getId(), recordId, deleted, chain);
            }
        } catch (RuntimeException e) {
            log.error("Workflows not started for record {}", recordId, e);
        }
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
    public Map<String, Object> runManual(UUID workflowId, UUID recordId) {
        workflowRunner.run(workflowId, recordId, false, WorkflowChain.from(WriteOrigin.USER));
        return Map.of("queued", true);
    }
}
