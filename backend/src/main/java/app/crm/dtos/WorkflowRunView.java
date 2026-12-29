package app.crm.dtos;

import app.crm.entities.WorkflowRun;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// un'esecuzione come si legge: status è quello salvato, o "SKIPPED" se tutte le sue azioni sono state saltate.
// skippedType è il nome del tipo spento, quando il motivo è quello
public record WorkflowRunView(UUID id, String status, Map<String, Object> input, List<Map<String, Object>> steps,
                              String error, Integer checkedRecords, Integer matchedRecords, Integer failedRecords,
                              Instant startedAt, Instant finishedAt, String skippedReason, String skippedType) {

    public static WorkflowRunView of(WorkflowRun run, String skippedReason, String skippedType) {
        return new WorkflowRunView(run.getId(), skippedReason != null ? "SKIPPED" : run.getStatus().name(), run.getInput(),
                run.getSteps(), run.getError(), run.getCheckedRecords(), run.getMatchedRecords(), run.getFailedRecords(),
                run.getStartedAt(), run.getFinishedAt(), skippedReason, skippedType);
    }
}
