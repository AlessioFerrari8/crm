package app.crm.services;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

// le automazioni partite una dall'altra fino a una scrittura, e da dove è cominciato tutto. Viaggia con WriteOptions e con gli
// eventi: chi ferma i giri infiniti e gli invii verso l'esterno guarda qui
public record WorkflowChain(WriteOrigin origin, List<Step> steps) {

    static final int MAX_DEPTH = 3;

    // recordId è null in un'automazione senza record
    public record Step(UUID workflowId, UUID recordId) {
    }

    public static WorkflowChain from(WriteOrigin origin) {
        return new WorkflowChain(origin, List.of());
    }

    public int depth() {
        return steps.size();
    }

    boolean contains(UUID workflowId, UUID recordId) {
        return steps.contains(new Step(workflowId, recordId));
    }

    WorkflowChain then(UUID workflowId, UUID recordId) {
        return new WorkflowChain(origin, Stream.concat(steps.stream(), Stream.of(new Step(workflowId, recordId))).toList());
    }

    // il testo letto dal modello (una mail, un form pubblico) può contenere istruzioni di terzi: se scrivere un record bastasse
    // a far partire una mail o un webhook, sarebbe il modo di portare dati fuori dal CRM
    boolean startedByAssistant() {
        return origin == WriteOrigin.MCP;
    }
}
