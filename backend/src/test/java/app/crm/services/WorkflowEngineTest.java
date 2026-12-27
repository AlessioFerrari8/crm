package app.crm.services;

import app.crm.entities.Record;
import app.crm.entities.Workflow;
import app.crm.events.RecordCreatedEvent;
import app.crm.events.RecordUpdatedEvent;
import app.crm.repositories.WorkflowRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkflowEngineTest {

    private static final WorkflowChain FROM_USER = WorkflowChain.from(WriteOrigin.USER);

    @Mock
    private WorkflowRepository workflowRepository;
    @Mock
    private WorkflowRunner runner;
    @InjectMocks
    private WorkflowEngine engine;

    private Workflow workflow(Map<String, Object> trigger, Map<String, Object> conditions) {
        Workflow wf = new Workflow();
        wf.setId(UUID.randomUUID());
        wf.setName("test-workflow");
        wf.setActive(true);
        wf.setTrigger(trigger);
        wf.setConditions(conditions);
        wf.setActions(List.of());
        return wf;
    }

    private Record record(String status, Map<String, Object> data) {
        Record r = new Record();
        r.setId(UUID.randomUUID());
        r.setStatus(status);
        r.setData(data);
        return r;
    }

    @Test
    void dispatchRunsOnlyWorkflowsMatchingTypeAndObjectKey() {
        Workflow matching = workflow(Map.of("type", "record.created", "objectKey", "lead"), null);
        Workflow nonMatching = workflow(Map.of("type", "record.created", "objectKey", "contact"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(matching, nonMatching));

        engine.onCreated(new RecordCreatedEvent("lead", record(null, Map.of()), WriteOrigin.USER, true, FROM_USER));

        verify(runner).run(eq(matching.getId()), any(), eq(false), any());
        verifyNoMoreInteractions(runner);
    }

    @Test
    void scheduleTriggerIsNotDispatchedByRecordEvents() {
        Workflow scheduled = workflow(Map.of("type", "schedule", "cron", "0 6 * * *"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(scheduled));

        engine.onCreated(new RecordCreatedEvent("invoice", record(null, Map.of()), WriteOrigin.USER, true, FROM_USER));

        verifyNoInteractions(runner);
    }

    @Test
    void fieldChangedFiresWhenWatchedFieldChangedEvenIfStatusUnchanged() {
        Workflow wf = workflow(Map.of("type", "field.changed", "objectKey", "lead", "field", "source"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(wf));

        Record after = record("new", Map.of("source", "referral"));
        engine.onUpdated(updated("lead", after, Map.of("source", "web")));

        verify(runner).run(eq(wf.getId()), any(), eq(false), any());
    }

    @Test
    void fieldChangedFiresWhenStatusChangedEvenIfWatchedFieldUnchanged() {
        Workflow wf = workflow(Map.of("type", "field.changed", "objectKey", "lead", "field", "source"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(wf));

        Record after = record("qualified", Map.of("source", "web"));
        engine.onUpdated(updated("lead", after, Map.of("source", "web")));

        verify(runner).run(eq(wf.getId()), any(), eq(false), any());
    }

    @Test
    void fieldChangedDoesNotFireWhenNeitherFieldNorStatusChanged() {
        Workflow wf = workflow(Map.of("type", "field.changed", "objectKey", "lead", "field", "source"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(wf));

        Record after = record("new", Map.of("source", "web"));
        engine.onUpdated(updated("lead", after, Map.of("source", "web")));

        verifyNoInteractions(runner);
    }

    @Test
    void fieldChangedIgnoresTheSameAmountWrittenDifferently() {
        Workflow wf = workflow(Map.of("type", "field.changed", "objectKey", "deal", "field", "amount"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(wf));

        Record after = record("new", Map.of("amount", new java.math.BigDecimal("500.00")));
        engine.onUpdated(updated("deal", after, Map.of("amount", 500.0)));

        verifyNoInteractions(runner);
    }

    @Test
    void aWorkflowDoesNotStartAgainOnTheSameRecordInTheSameChain() {
        Workflow a = workflow(Map.of("type", "record.updated", "objectKey", "lead"), null);
        Workflow b = workflow(Map.of("type", "record.updated", "objectKey", "lead"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(a, b));
        Record lead = record("new", Map.of());
        WorkflowChain chain = FROM_USER.then(a.getId(), lead.getId());

        engine.onUpdated(new RecordUpdatedEvent("lead", lead, Map.of(), "new", Map.of(), "new", WriteOrigin.WORKFLOW, true, chain));

        verify(runner).run(b.getId(), lead.getId(), false, chain);
        verifyNoMoreInteractions(runner);
    }

    @Test
    void aChainStopsAfterThreeSteps() {
        Workflow wf = workflow(Map.of("type", "record.created"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(wf));
        WorkflowChain chain = FROM_USER;
        for (int i = 0; i < 3; i++) chain = chain.then(UUID.randomUUID(), null);

        engine.onCreated(new RecordCreatedEvent("lead", record(null, Map.of()), WriteOrigin.WORKFLOW, true, chain));
        verify(runner).run(eq(wf.getId()), any(), eq(false), eq(chain));

        engine.onCreated(new RecordCreatedEvent("lead", record(null, Map.of()), WriteOrigin.WORKFLOW, true, chain.then(UUID.randomUUID(), null)));
        verifyNoMoreInteractions(runner);
    }

    @Test
    void anErrorWhileStartingNeverReachesWhoSaved() {
        when(workflowRepository.findByIsActiveTrue()).thenThrow(new IllegalStateException("rotto"));
        assertDoesNotThrow(() -> engine.onCreated(new RecordCreatedEvent("lead", record(null, Map.of()), WriteOrigin.USER, true, FROM_USER)));
    }

    private static RecordUpdatedEvent updated(String key, Record after, Map<String, Object> before) {
        return new RecordUpdatedEvent(key, after, before, "new", after.getData(), after.getStatus(), WriteOrigin.USER, true, FROM_USER);
    }
}
