package app.crm.config;

import app.crm.AbstractIntegrationTest;
import app.crm.entities.Workflow;
import app.crm.repositories.WorkflowRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

// chi aggiunge un lavoro a orario deve farlo aspettare che l'avvio sia finito
class ScheduledJobsTest extends AbstractIntegrationTest {

    @Autowired private ApplicationContext context;
    @Autowired private WorkflowRepository workflows;

    @Test
    void everyJobKnowsAboutTheStartupGate() {
        List<String> without = new ArrayList<>();
        for (Object bean : context.getBeansOfType(Object.class, false, false).values()) {
            Class<?> type = ClassUtils.getUserClass(bean);
            if (!type.getName().startsWith("app.crm.")) continue;
            boolean scheduled = Arrays.stream(ReflectionUtils.getAllDeclaredMethods(type))
                    .anyMatch(m -> AnnotatedElementUtils.hasAnnotation(m, Scheduled.class));
            boolean gated = Arrays.stream(type.getDeclaredFields()).map(Field::getType).anyMatch(StartupGate.class::equals);
            if (scheduled && !gated) without.add(type.getSimpleName());
        }
        // tiene solo vive le connessioni aperte, il database non lo tocca
        assertEquals(List.of("SseNotificationHub"), without);
    }

    @Test
    void anOccurrenceIsTakenOnlyOnce() {
        Workflow wf = new Workflow();
        wf.setName("Ogni mattina");
        wf.setActive(false);
        wf.setTrigger(Map.of("type", "schedule"));
        wf = workflows.saveAndFlush(wf);
        try {
            Instant changed = workflows.findById(wf.getId()).orElseThrow().getUpdatedAt();
            Instant due = Instant.parse("2026-03-11T06:00:00Z");
            assertEquals(1, workflows.claimRun(wf.getId(), due, due.plusSeconds(1)));
            assertEquals(0, workflows.claimRun(wf.getId(), due, due.plusSeconds(2)));
            assertEquals(1, workflows.claimRun(wf.getId(), due.plusSeconds(86400), due.plusSeconds(86401)));
            // un giro non è una modifica: il calcolo della scadenza dopo parte anche da qui
            assertEquals(changed, workflows.findById(wf.getId()).orElseThrow().getUpdatedAt());
        } finally {
            workflows.delete(wf);
        }
    }
}
