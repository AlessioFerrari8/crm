package app.crm.services;

import app.crm.entities.Workflow;
import app.crm.entities.WorkflowRun;
import app.crm.entities.WorkflowRunStatus;
import app.crm.i18n.Messages;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordRepository;
import app.crm.repositories.WorkflowRepository;
import app.crm.repositories.WorkflowRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkflowRunnerTest {

    private static final WorkflowChain FROM_USER = WorkflowChain.from(WriteOrigin.USER);

    @Mock private WorkflowRepository workflowRepository;
    @Mock private WorkflowRunRepository workflowRunRepository;
    @Mock private ObjectTypeRepository objectTypeRepository;
    @Mock private RecordRepository recordRepository;
    @Mock private GraphWorkflowRunner graphWorkflowRunner;
    @Mock private WorkflowActionExecutor workflowActionExecutor;

    private WorkflowRunner runner;
    private Workflow wf;

    @BeforeEach
    void setUp() throws IOException {
        runner = new WorkflowRunner(workflowRepository, workflowRunRepository, objectTypeRepository, recordRepository,
                new ConditionEvaluator(), graphWorkflowRunner, workflowActionExecutor, new Messages(),
                mock(PlatformTransactionManager.class));
        lenient().when(workflowRunRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        wf = new Workflow();
        wf.setId(UUID.randomUUID());
        wf.setActive(true);
        wf.setTrigger(Map.of("type", "schedule"));
        wf.setActions(List.of(Map.of("type", "notify_user", "target", "owner")));
        when(workflowRepository.findById(wf.getId())).thenReturn(Optional.of(wf));
    }

    private WorkflowRun lastSaved() {
        ArgumentCaptor<WorkflowRun> captor = ArgumentCaptor.forClass(WorkflowRun.class);
        verify(workflowRunRepository, times(2)).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void aWorkflowWhoseConditionsAreNotMetLeavesNoRow() {
        wf.setConditions(Map.of("all", List.of(Map.of("field", "stage", "op", "eq", "value", "won"))));
        runner.run(wf.getId(), null, false, FROM_USER);
        verify(workflowRunRepository, never()).save(any());
    }

    @Test
    void aWorkflowSwitchedOffMeanwhileDoesNotRun() {
        wf.setActive(false);
        runner.run(wf.getId(), null, false, FROM_USER);
        verify(workflowRunRepository, never()).save(any());
    }

    @Test
    void aRunKeepsItsSteps() {
        when(workflowActionExecutor.execute(any(), any(), any())).thenReturn(Map.of("notified", true));
        runner.run(wf.getId(), null, false, FROM_USER);
        assertEquals(WorkflowRunStatus.SUCCESS, lastSaved().getStatus());
    }

    // la colonna tiene 255 caratteri: senza taglio l'esecuzione resterebbe "in corso" per sempre
    @Test
    void aFailedRunKeepsTheStartOfALongError() {
        when(workflowActionExecutor.execute(any(), any(), any())).thenThrow(new RuntimeException("boom" + "!".repeat(1000)));
        runner.run(wf.getId(), null, false, FROM_USER);
        WorkflowRun run = lastSaved();
        assertEquals(WorkflowRunStatus.FAILED, run.getStatus());
        assertEquals("boom" + "!".repeat(251), run.getError());
    }

    // un intervallo più corto del giro: il secondo si salta, o manderebbe due volte la stessa mail
    @Test
    void aPassStillRunningIsNotStartedTwice() {
        when(workflowActionExecutor.execute(any(), any(), any())).thenAnswer(inv -> {
            runner.runScheduled(wf.getId());
            return Map.of();
        });
        runner.runScheduled(wf.getId());
        verify(workflowActionExecutor, times(1)).execute(any(), any(), any());
        assertEquals(WorkflowRunStatus.SUCCESS, lastSaved().getStatus());
    }
}
