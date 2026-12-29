package app.crm.services;

import app.crm.entities.Workflow;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

// un'automazione al lavoro su un record. chain comprende già questo passo. created: i promemoria e le attività nati da questa
// esecuzione, che non sono doppioni uno dell'altro anche se scadono lo stesso giorno. actions: le sue azioni in ordine
public record WorkflowExecution(UUID workflowId, WorkflowChain chain, Set<UUID> created, List<?> actions) {

    static WorkflowExecution of(Workflow wf, UUID recordId, WorkflowChain before) {
        return new WorkflowExecution(wf.getId(), before.then(wf.getId(), recordId), new HashSet<>(), actionsOf(wf));
    }

    // quante azioni dello stesso tipo vengono prima di questa: aggiungerne di altro genere non sposta niente
    String position(Map<String, Object> action) {
        int before = 0;
        for (Object other : actions) {
            if (other == action) break;
            if (other instanceof Map<?, ?> map && Objects.equals(map.get("type"), action.get("type"))) before++;
        }
        return String.valueOf(before);
    }

    // il grafo, se c'è, altrimenti l'elenco: la stessa scelta di WorkflowRunner
    private static List<?> actionsOf(Workflow wf) {
        Map<String, Object> graph = wf.getGraph();
        if (graph != null && graph.get("nodes") instanceof List<?> nodes && !nodes.isEmpty()) {
            return nodes.stream().filter(n -> n instanceof Map<?, ?> node && "action".equals(node.get("type")))
                    .map(n -> ((Map<?, ?>) n).get("data")).filter(Objects::nonNull).toList();
        }
        return wf.getActions() != null ? wf.getActions() : List.of();
    }
}
