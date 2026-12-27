package app.crm.services;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// un'automazione al lavoro su un record. chain comprende già questo passo. created: i promemoria e le attività nati da questa
// esecuzione, che non sono doppioni uno dell'altro anche se scadono lo stesso giorno
public record WorkflowExecution(UUID workflowId, WorkflowChain chain, Set<UUID> created) {

    static WorkflowExecution of(UUID workflowId, UUID recordId, WorkflowChain before) {
        return new WorkflowExecution(workflowId, before.then(workflowId, recordId), new HashSet<>());
    }
}
