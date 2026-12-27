package app.crm.services;

import app.crm.config.StartupGate;
import app.crm.entities.Workflow;
import app.crm.modules.ModuleService;
import app.crm.repositories.WorkflowRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@MockitoSettings(strictness = Strictness.LENIENT)
class WorkflowSchedulerTest {

    @Mock private WorkflowRepository repository;
    @Mock private WorkflowEngine engine;
    @Mock private StartupGate gate;
    @Mock private ModuleService modules;
    private WorkflowScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new WorkflowScheduler(repository, engine, gate, modules);
        ReflectionTestUtils.setField(scheduler, "timezone", "Europe/Rome");
    }

    private Workflow scheduled(String cron, String changedAt) {
        Workflow wf = new Workflow();
        wf.setId(UUID.randomUUID());
        Map<String, Object> trigger = new HashMap<>(Map.of("type", "schedule"));
        if (cron != null) trigger.put("cron", cron);
        wf.setTrigger(trigger);
        wf.setCreatedAt(Instant.parse(changedAt));
        wf.setUpdatedAt(Instant.parse(changedAt));
        when(repository.claimRun(any(), any(), any())).thenAnswer(call -> {
            wf.setLastRunAt(call.getArgument(2));
            return 1;
        });
        when(repository.findByIsActiveTrue()).thenReturn(List.of(wf));
        return wf;
    }

    // un giro al minuto fra i due istanti, come nel server: torna quante volte il workflow è partito
    private long runs(String from, String to) {
        long before = started();
        for (Instant t = Instant.parse(from); t.isBefore(Instant.parse(to)); t = t.plus(Duration.ofMinutes(1))) scheduler.runDue(t);
        return started() - before;
    }

    private long started() {
        return mockingDetails(engine).getInvocations().size();
    }

    @Test
    void aDailyWorkflowRunsOnceADayAtItsHourInRome() {
        scheduled("0 7 * * *", "2026-03-10T12:00:00Z");
        assertEquals(0, runs("2026-03-10T12:01:00Z", "2026-03-11T06:00:00Z"));
        assertEquals(1, runs("2026-03-11T06:00:00Z", "2026-03-11T06:01:00Z"));
        assertEquals(0, runs("2026-03-11T06:01:00Z", "2026-03-12T06:00:00Z"));
        // l'ora legale parte il 29: le 7 di Roma diventano le 5 UTC
        assertEquals(1, runs("2026-03-30T05:00:00Z", "2026-03-30T05:01:00Z"));
        assertEquals(1, runs("2026-03-31T05:00:00Z", "2026-03-31T05:01:00Z"));
    }

    @Test
    void thePastIsRecoveredAtMostOnce() {
        scheduled("0 7 * * *", "2025-06-01T00:00:00Z");
        assertEquals(1, runs("2026-03-11T15:20:00Z", "2026-03-12T06:00:00Z"));
    }

    @Test
    void aWorkflowSwitchedBackOnWaitsForItsTurn() {
        Workflow wf = scheduled("0 7 * * *", "2026-03-11T15:00:00Z");
        wf.setLastRunAt(Instant.parse("2025-06-01T06:00:00Z"));
        assertEquals(0, runs("2026-03-11T15:01:00Z", "2026-03-12T06:00:00Z"));
    }

    @Test
    void withoutACronItRunsOnceADay() {
        scheduled(null, "2026-03-10T12:00:00Z");
        assertEquals(3, runs("2026-03-10T12:01:00Z", "2026-03-13T12:00:00Z"));
    }

    @Test
    void aRunTakenByAnotherInstanceIsNotRepeated() {
        scheduled("0 7 * * *", "2026-03-10T12:00:00Z");
        when(repository.claimRun(any(), any(), any())).thenReturn(0);
        assertEquals(0, runs("2026-03-11T06:00:00Z", "2026-03-11T06:05:00Z"));
    }

    @Test
    void anInvalidCronIsLoggedOnceAndSkipped(CapturedOutput output) {
        Workflow broken = scheduled("ogni mattina", "2026-03-10T12:00:00Z");
        Workflow good = scheduled("*/10 * * * *", "2026-03-10T12:00:00Z");
        when(repository.findByIsActiveTrue()).thenReturn(List.of(broken, good));
        assertEquals(3, runs("2026-03-10T12:01:00Z", "2026-03-10T12:31:00Z"));
        verify(engine, never()).runScheduled(broken);
        assertEquals(2, output.getOut().split("invalid cron", -1).length);
    }

    @Test
    void aFailingWorkflowDoesNotStopTheOthersNorRepeat() {
        Workflow wf = scheduled("0 7 * * *", "2026-03-10T12:00:00Z");
        doThrow(new IllegalStateException("rotto")).when(engine).runScheduled(wf);
        assertEquals(1, runs("2026-03-11T06:00:00Z", "2026-03-11T06:05:00Z"));
    }

    @Test
    void nothingStartsBeforeTheStartupWorkIsDone() {
        scheduler.handle();
        verifyNoInteractions(repository, engine);
    }

    @Test
    void aTypeThatIsOffSkipsItsTurnAndDoesNotCatchUp() {
        Workflow wf = scheduled("0 0 7 * * *", "2026-07-01T10:00:00Z");
        wf.getTrigger().put("objectKey", "invoice");

        assertEquals(0, runs("2026-07-02T00:00:00Z", "2026-07-02T12:00:00Z"));
        when(modules.isTypeEnabled("invoice")).thenReturn(true);
        assertEquals(0, runs("2026-07-02T12:00:00Z", "2026-07-02T20:00:00Z"));
        assertEquals(1, runs("2026-07-03T00:00:00Z", "2026-07-03T12:00:00Z"));
    }
}
