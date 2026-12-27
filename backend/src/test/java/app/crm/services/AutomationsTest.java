package app.crm.services;

import app.crm.authz.AbstractAuthzTest;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.entities.Workflow;
import app.crm.entities.WorkflowRun;
import app.crm.entities.WorkflowRunStatus;
import app.crm.repositories.WorkflowRepository;
import app.crm.repositories.WorkflowRunRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// il giro vero, dal salvataggio all'esecuzione in un altro thread
class AutomationsTest extends AbstractAuthzTest {

    @Autowired private RecordsService recordsService;
    @Autowired private WorkflowRepository workflows;
    @Autowired private WorkflowRunRepository runs;
    @Autowired private WorkflowRunner runner;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;

    private final List<Workflow> mine = new ArrayList<>();
    private User owner;

    @BeforeEach
    void people() {
        owner = user(systemRole("owner"));
    }

    @AfterEach
    void cleanup() {
        for (Workflow wf : mine) {
            jdbc.update("DELETE FROM workflow_run WHERE workflow_id = ?", wf.getId());
            workflows.deleteById(wf.getId());
        }
    }

    // name: il nome del record, così ogni test fa partire solo le sue
    @SafeVarargs
    private Workflow workflow(Map<String, Object> trigger, String name, Map<String, Object>... actions) {
        Workflow wf = new Workflow();
        wf.setName("Prova");
        wf.setActive(true);
        wf.setTrigger(trigger);
        if (name != null) wf.setConditions(Map.of("field", "name", "op", "contains", "value", name));
        wf.setActions(List.of(actions));
        mine.add(workflows.save(wf));
        return wf;
    }

    private Record company(String name) {
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(new HashMap<>(Map.of("name", name)));
        return recordsService.create(actor(owner), "company", dto, null);
    }

    private List<WorkflowRun> runsOf(Workflow wf) {
        return runs.findTop20ByWorkflow_IdOrderByStartedAtDesc(wf.getId());
    }

    private WorkflowRun finished(Workflow wf) {
        await().atMost(Duration.ofSeconds(10)).until(() -> runsOf(wf).stream().anyMatch(r -> r.getFinishedAt() != null));
        return runsOf(wf).getFirst();
    }

    // senza il proxy @Async: si lavora in questo thread
    private WorkflowRunner here() {
        return AopTestUtils.getUltimateTargetObject(runner);
    }

    private static Map<String, Object> set(Map<String, Object> values) {
        return Map.of("type", "update_record", "set", values);
    }

    @Test
    void anAutomationStartsAfterTheSaveAndNotOnRollback() {
        Workflow wf = workflow(Map.of("type", "record.created", "objectKey", "company"), "Commit", set(Map.of("notes", "visto")));

        tx.executeWithoutResult(status -> {
            company("Commit annullato");
            status.setRollbackOnly();
        });
        Record saved = tx.execute(status -> {
            Record r = company("Commit buono");
            assertThat(runsOf(wf)).isEmpty();
            return r;
        });

        assertThat(finished(wf).getStatus()).isEqualTo(WorkflowRunStatus.SUCCESS);
        assertThat(reload(saved).getData()).containsEntry("notes", "visto");
        assertThat(runsOf(wf)).hasSize(1);
    }

    @Test
    void aFailingAutomationLeavesTheSaveAlone() {
        Workflow wf = workflow(Map.of("type", "record.created", "objectKey", "company"), "Rifiutata",
                Map.of("type", "create_record", "objectKey", "opportunity", "map", Map.of("name", "x", "stage", "inventato")));

        Record saved = company("Rifiutata srl");

        WorkflowRun run = finished(wf);
        assertThat(run.getStatus()).isEqualTo(WorkflowRunStatus.FAILED);
        assertThat(run.getError()).isNotBlank();
        assertThat(records.findById(saved.getId())).isPresent();
    }

    // con la coda piena l'automazione gira nel thread di chi ha salvato, dentro la fine della sua transazione
    @Test
    void workDoneInTheThreadThatSavedIsNotLost() {
        Workflow wf = workflow(Map.of("type", "record.updated", "objectKey", "company"), null, set(Map.of("notes", "scritto")));
        Record company = record("company", owner, "name", "Coda piena");

        tx.executeWithoutResult(status -> TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                here().run(wf.getId(), company.getId(), false, WorkflowChain.from(WriteOrigin.USER));
            }
        }));

        assertThat(runsOf(wf)).singleElement().matches(r -> r.getStatus() == WorkflowRunStatus.SUCCESS);
        assertThat(reload(company).getData()).containsEntry("notes", "scritto");
    }

    @Test
    void aRecordDeletedMeanwhileIsSkipped() {
        Workflow wf = workflow(Map.of("type", "record.updated", "objectKey", "company"), null, set(Map.of("notes", "no")));
        Record gone = record("company", owner, "name", "Sparita");
        gone.setDeleted(true);
        records.save(gone);

        here().run(wf.getId(), gone.getId(), false, WorkflowChain.from(WriteOrigin.USER));
        assertThat(runsOf(wf)).isEmpty();

        here().run(wf.getId(), gone.getId(), true, WorkflowChain.from(WriteOrigin.USER));
        assertThat(runsOf(wf)).hasSize(1);
    }

    @Test
    void aScheduledPassHandlesEveryRecordAndKeepsOneRow() {
        String tag = "Giro " + UUID.randomUUID();
        Workflow wf = workflow(Map.of("type", "schedule", "objectKey", "opportunity"), tag, set(Map.of("stage", "won")));
        List<Record> deals = new ArrayList<>();
        for (int i = 0; i < 500; i++) deals.add(record("opportunity", owner, "name", tag + " " + i, "stage", "prospect"));
        Record other = record("opportunity", owner, "name", "Un'altra", "stage", "prospect");

        here().runScheduled(wf.getId());

        assertThat(runsOf(wf)).singleElement().satisfies(run -> {
            assertThat(run.getStatus()).isEqualTo(WorkflowRunStatus.SUCCESS);
            assertThat(run.getCheckedRecords()).isGreaterThanOrEqualTo(501);
            assertThat(run.getMatchedRecords()).isEqualTo(500);
            assertThat(run.getFailedRecords()).isZero();
            assertThat(run.getSteps()).hasSize(100);
        });
        assertThat(deals).allMatch(d -> "won".equals(reload(d).getStatus()));
        assertThat(reload(other).getData()).containsEntry("stage", "prospect");
    }

    @Test
    void oneBrokenRecordDoesNotStopThePass() {
        String tag = "Guasto " + UUID.randomUUID();
        Workflow wf = workflow(Map.of("type", "schedule", "objectKey", "company"), tag, Map.of("type", "create_record",
                "objectKey", "opportunity", "map", Map.of("name", "Da {{record.name}}", "stage", "{{record.notes}}")));
        for (String stage : List.of("prospect", "inventato", "won")) {
            record("company", owner, "name", tag + " " + stage, "notes", stage);
        }

        here().runScheduled(wf.getId());

        assertThat(runsOf(wf)).singleElement().satisfies(run -> {
            assertThat(run.getStatus()).isEqualTo(WorkflowRunStatus.FAILED);
            assertThat(run.getMatchedRecords()).isEqualTo(3);
            assertThat(run.getFailedRecords()).isEqualTo(1);
            assertThat(run.getError()).startsWith(tag + " inventato: ");
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM record WHERE title LIKE ?", Integer.class, "Da " + tag + "%")).isEqualTo(2);
    }

    @Test
    void aMonthOfDailyRunsLeavesOneReminder() {
        String name = "Contratto " + UUID.randomUUID();
        Workflow wf = workflow(Map.of("type", "schedule", "objectKey", "contract"), null,
                Map.of("type", "create_reminder", "title", "Rinnovo {{record.title}}", "dueField", "endDate", "offsetDays", 7),
                Map.of("type", "create_task", "title", "Chiama", "dueField", "endDate"),
                Map.of("type", "create_task", "title", "Prepara", "dueField", "endDate"));
        wf.setConditions(Map.of("field", "title", "op", "eq", "value", name));
        workflows.save(wf);
        LocalDate end = LocalDate.now().plusDays(20);
        Record contract = record("contract", owner, "title", name, "endDate", end.toString());

        for (int day = 0; day < 30; day++) {
            here().runScheduled(wf.getId());
            // fatto, poi nel cestino: non torna
            if (day == 10) jdbc.update("UPDATE record SET data = data || '{\"done\": true}' WHERE data ->> 'sourceId' = ?", contract.getId().toString());
            if (day == 20) jdbc.update("UPDATE record SET is_deleted = true WHERE data ->> 'sourceId' = ?", contract.getId().toString());
        }
        assertThat(bornFrom(contract, "sourceDue")).hasSize(3).containsOnly(end.toString());
        assertThat(bornFrom(contract, "sourceWorkflow")).containsOnly(wf.getId().toString());
        assertThat(bornFrom(contract, "sourceObject")).containsOnly("contract");

        // prorogato: la scadenza nuova ne vuole di nuovi
        contract.setData(new HashMap<>(Map.of("title", name, "endDate", end.plusYears(1).toString())));
        records.save(contract);
        here().runScheduled(wf.getId());
        assertThat(bornFrom(contract, "sourceDue")).hasSize(6);
    }

    private List<String> bornFrom(Record source, String field) {
        return jdbc.queryForList("SELECT data ->> ? FROM record WHERE data ->> 'sourceId' = ?", String.class, field, source.getId().toString());
    }

    @Test
    void anInvalidCronIsShownOnTheWorkflow() throws Exception {
        Workflow broken = workflow(Map.of("type", "schedule", "cron", "ogni mattina"), null);
        Workflow good = workflow(Map.of("type", "schedule", "cron", "0 7 * * 1-5"), null);

        assertThat(JsonPath.<String>read(mvc.perform(get("/api/workflows/{id}", broken.getId()).with(as(owner))).andReturn().getResponse().getContentAsString(),
                "$.workflow.cronError")).isEqualTo("WORKFLOW_CRON_INVALID");
        assertThat(JsonPath.<String>read(mvc.perform(get("/api/workflows/{id}", good.getId()).with(as(owner))).andReturn().getResponse().getContentAsString(),
                "$.workflow.cronError")).isNull();
    }
}
