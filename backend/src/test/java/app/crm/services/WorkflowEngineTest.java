package app.crm.services;

import static org.mockito.Mockito.lenient;
import org.junit.jupiter.api.BeforeEach;
import app.crm.entities.ObjectType;
import app.crm.modules.ModuleService;
import app.crm.entities.Record;
import app.crm.entities.Workflow;
import app.crm.events.RecordCreatedEvent;
import app.crm.events.RecordUpdatedEvent;
import app.crm.repositories.RecordRepository;
import app.crm.repositories.WorkflowRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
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
    @Mock
    private RecordRepository recordRepository;
    @Spy
    private ConditionEvaluator conditionEvaluator;
    @Mock
    private ModuleService moduleService;
    @InjectMocks
    private WorkflowEngine engine;

    @BeforeEach
    void everythingOn() {
        lenient().when(moduleService.isTypeEnabled(any())).thenReturn(true);
    }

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
        ObjectType type = new ObjectType();
        type.setKey("lead");
        r.setObjectType(type);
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

        verify(runner).queue(eq(matching), any());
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

        verify(runner).queue(eq(wf), any());
    }

    @Test
    void fieldChangedFiresWhenStatusChangedEvenIfWatchedFieldUnchanged() {
        Workflow wf = workflow(Map.of("type", "field.changed", "objectKey", "lead", "field", "source"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(wf));

        Record after = record("qualified", Map.of("source", "web"));
        engine.onUpdated(updated("lead", after, Map.of("source", "web")));

        verify(runner).queue(eq(wf), any());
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

        verify(runner).queue(b, new WorkflowJob(lead.getId(), false, chain, "new", Map.of()));
        verifyNoMoreInteractions(runner);
    }

    @Test
    void aChainStopsAfterThreeSteps() {
        Workflow wf = workflow(Map.of("type", "record.created"), null);
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(wf));
        WorkflowChain chain = FROM_USER;
        for (int i = 0; i < 3; i++) chain = chain.then(UUID.randomUUID(), null);

        engine.onCreated(new RecordCreatedEvent("lead", record(null, Map.of()), WriteOrigin.WORKFLOW, true, chain));
        verify(runner).queue(eq(wf), any());

        engine.onCreated(new RecordCreatedEvent("lead", record(null, Map.of()), WriteOrigin.WORKFLOW, true, chain.then(UUID.randomUUID(), null)));
        verifyNoMoreInteractions(runner);
    }

    // il record può essere già cambiato di nuovo: contano i valori della modifica che pubblica l'evento
    @Test
    void conditionsLookAtTheChangeThatPublishedTheEvent() {
        Workflow won = workflow(Map.of("type", "field.changed", "objectKey", "deal", "field", "stage"),
                Map.of("field", "stage", "op", "eq", "value", "won"));
        when(workflowRepository.findByIsActiveTrue()).thenReturn(List.of(won));
        Record deal = record("lost", Map.of("stage", "lost"));

        engine.onUpdated(new RecordUpdatedEvent("deal", deal, Map.of("stage", "new"), "new", Map.of("stage", "talks"), "talks", WriteOrigin.USER, true, FROM_USER));
        verifyNoInteractions(runner);

        engine.onUpdated(new RecordUpdatedEvent("deal", deal, Map.of("stage", "talks"), "talks", Map.of("stage", "won"), "won", WriteOrigin.USER, true, FROM_USER));
        verify(runner).queue(won, new WorkflowJob(deal.getId(), false, FROM_USER, "won", Map.of("stage", "won")));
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
