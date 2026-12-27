package it.northleap.backend.authz;

import it.northleap.backend.entities.Record;
import it.northleap.backend.services.WorkflowActionExecutor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorkflowStatusTest extends AbstractAuthzTest {

    @Autowired private WorkflowActionExecutor executor;

    // come da un workflow a orario: il record arriva staccato dalla sessione che l'ha letto
    @Test
    void aScheduledUpdateMovesTheDealInTheColumnAndInItsData() {
        Record deal = reload(record("opportunity", null, "name", "Tetto", "stage", "prospect"));

        executor.execute(Map.of("type", "update_record", "set", Map.of("stage", "won")), deal);

        assertEquals("won", reload(deal).getStatus());
        assertEquals("won", reload(deal).getData().get("stage"));
    }
}
