package app.crm.services;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import org.springframework.http.MediaType;
import app.crm.authz.AbstractAuthzTest;
import app.crm.dtos.BulkAction;
import app.crm.dtos.BulkRecordsRequest;
import app.crm.dtos.DocumentLineDto;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.DocumentLine;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// il giro vero, dal salvataggio all'esecuzione in un altro thread
class AutomationsTest extends AbstractAuthzTest {

    @Autowired private RecordsService recordsService;
    @Autowired private WorkflowRepository workflows;
    @Autowired private WorkflowRunRepository runs;
    @Autowired private WorkflowRunner runner;
    @Autowired private DocumentLineService lines;
    @Autowired @Qualifier("workflowTaskExecutor") private ThreadPoolTaskExecutor executor;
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

    private WorkflowJob job(Record record, boolean deleted) {
        return new WorkflowJob(record.getId(), deleted, WorkflowChain.from(WriteOrigin.USER), null, null);
    }

    // come l'ha lasciata un programma fermato: scritta, e nessuno che la esegue
    private WorkflowRun left(Workflow wf, WorkflowRunStatus status, WorkflowJob job) {
        WorkflowRun run = new WorkflowRun();
        run.setWorkflow(wf);
        run.setStatus(status);
        run.setJob(job);
        run.setStartedAt(Instant.now().minus(Duration.ofDays(1)));
        return runs.save(run);
    }

    @Test
    void aRecordDeletedMeanwhileIsSkipped() {
        Workflow wf = workflow(Map.of("type", "record.updated", "objectKey", "company"), null, set(Map.of("notes", "no")));
        Record gone = record("company", owner, "name", "Sparita");
        gone.setDeleted(true);
        records.save(gone);

        here().run(new WorkflowRunner.Queued(left(wf, WorkflowRunStatus.PENDING, job(gone, false)).getId()));
        assertThat(runsOf(wf)).isEmpty();

        here().run(new WorkflowRunner.Queued(left(wf, WorkflowRunStatus.PENDING, job(gone, true)).getId()));
        assertThat(runsOf(wf)).hasSize(1);
    }

    @Test
    void aRestartResumesTheQueueAndClosesWhatWasHalfway() {
        Workflow wf = workflow(Map.of("type", "record.updated", "objectKey", "company"), null, set(Map.of("notes", "ripresa")));
        Record waiting = record("company", owner, "name", "In coda");
        Record halfway = record("company", owner, "name", "A metà");
        UUID queued = left(wf, WorkflowRunStatus.PENDING, job(waiting, false)).getId();
        UUID broken = left(wf, WorkflowRunStatus.RUNNING, job(halfway, false)).getId();

        runner.resume();

        await().atMost(Duration.ofSeconds(10)).until(() -> runs.findById(queued).orElseThrow().getFinishedAt() != null);
        assertThat(runs.findById(queued).orElseThrow().getStatus()).isEqualTo(WorkflowRunStatus.SUCCESS);
        assertThat(reload(waiting).getData()).containsEntry("notes", "ripresa");
        assertThat(runs.findById(broken).orElseThrow()).satisfies(run -> {
            assertThat(run.getStatus()).isEqualTo(WorkflowRunStatus.FAILED);
            assertThat(run.getError()).startsWith("Interrotta");
        });
        assertThat(reload(halfway).getData()).doesNotContainKey("notes");
    }

    // con tutti i thread occupati la seconda modifica arriva prima che tocchi alla prima. Vale anche per le condizioni di un grafo
    @Test
    void twoQuickStageChangesStartTheWonAutomationOnce() {
        String name = "Tetto " + UUID.randomUUID();
        Map<String, Object> won = Map.of("field", "stage", "op", "eq", "value", "won");
        Map<String, Object> trigger = Map.of("type", "field.changed", "objectKey", "opportunity", "field", "stage");
        Workflow linear = workflow(trigger, null, create("Progetto {{record.name}}"));
        linear.setConditions(Map.of("all", List.of(won, Map.of("field", "name", "op", "eq", "value", name))));
        workflows.save(linear);
        Workflow graph = workflow(trigger, name);
        graph.setGraph(Map.of("nodes", List.of(Map.of("id", "t", "type", "trigger"), Map.of("id", "c", "type", "condition", "data", won),
                        Map.of("id", "a", "type", "action", "data", create("Cantiere {{record.name}}"))),
                "edges", List.of(Map.of("source", "t", "target", "c"), Map.of("source", "c", "target", "a", "sourceHandle", "true"))));
        workflows.save(graph);
        Record deal = record("opportunity", owner, "name", name, "stage", "prospect");

        CountDownLatch busy = new CountDownLatch(1);
        for (int i = 0; i < executor.getCorePoolSize(); i++) executor.execute(() -> {
            try {
                busy.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        for (String stage : List.of("proposal", "won", "lost")) save("opportunity", deal, Map.of("stage", stage));
        assertThat(runsOf(linear)).singleElement().matches(r -> r.getStatus() == WorkflowRunStatus.PENDING);
        busy.countDown();

        await().atMost(Duration.ofSeconds(10)).until(() -> runsOf(graph).size() == 3
                && runsOf(graph).stream().allMatch(r -> r.getFinishedAt() != null) && finished(linear) != null);
        assertThat(titled("Progetto " + name)).isEqualTo(1);
        assertThat(titled("Cantiere " + name)).isEqualTo(1);
    }

    @Test
    void sendingBackTheSameValuesStartsNothing() {
        Record quote = record("quote", owner, "number", "EQ-1", "subject", "Uguale", "status", "draft");
        lines.replaceAll(actor(owner), quote.getId(), line());
        Workflow wf = workflow(Map.of("type", "record.updated", "objectKey", "quote"), null, set(Map.of()));

        lines.replaceAll(actor(owner), quote.getId(), line());
        save("quote", quote, Map.of("subject", "Uguale"));
        assertThat(runsOf(wf)).isEmpty();

        save("quote", quote, Map.of("subject", "Diverso"));
        assertThat(runsOf(wf)).hasSize(1);
        finished(wf);
    }

    // chi salva non deve mai lavorare per la coda: con una connessione in mano ne aspetterebbe un'altra, e il pool si blocca
    @Test
    void twoMassChangesAndAChainAllRun() throws Exception {
        String tag = "Massa " + UUID.randomUUID();
        Workflow first = workflow(Map.of("type", "field.changed", "objectKey", "company", "field", "phone"), tag, set(Map.of("notes", "uno")));
        Workflow second = workflow(Map.of("type", "field.changed", "objectKey", "company", "field", "notes"), tag,
                set(Map.of("website", "https://due.it")));
        try (ExecutorService people = Executors.newFixedThreadPool(2)) {
            List<Future<?>> changes = new ArrayList<>();
            for (int p = 0; p < 2; p++) {
                BulkRecordsRequest request = new BulkRecordsRequest();
                request.setIds(IntStream.range(0, 250).mapToObj(i -> record("company", owner, "name", tag + " " + i).getId()).toList());
                request.setAction(BulkAction.UPDATE);
                request.setSet(Map.of("phone", "0461 5"));
                changes.add(people.submit(() -> recordsService.bulk(actor(owner), "company", request, null)));
            }
            for (Future<?> change : changes) change.get(30, TimeUnit.SECONDS);
        }
        await().atMost(Duration.ofSeconds(90)).untilAsserted(() -> {
            assertThat(successes(first)).isEqualTo(500);
            assertThat(successes(second)).isEqualTo(500);
        });
    }

    private int successes(Workflow wf) {
        return jdbc.queryForObject("SELECT count(*) FROM workflow_run WHERE workflow_id = ? AND status = 'SUCCESS'", Integer.class, wf.getId());
    }

    private int titled(String title) {
        return jdbc.queryForObject("SELECT count(*) FROM record WHERE title = ?", Integer.class, title);
    }

    private static Map<String, Object> create(String name) {
        return Map.of("type", "create_record", "objectKey", "company", "map", Map.of("name", name));
    }

    private void save(String type, Record record, Map<String, Object> data) {
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(new HashMap<>(data));
        recordsService.update(actor(owner), type, record.getId(), dto, null);
    }

    private static List<DocumentLineDto> line() {
        return List.of(new DocumentLineDto(DocumentLine.LineKind.values()[0], null, "Voce", BigDecimal.ONE, null, BigDecimal.TEN,
                DocumentLine.DiscountType.PERCENT, null, null));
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

    @Test
    void theSecondReminderIsMadeAfterAPassThatStoppedHalfway() {
        String name = "Contratto " + UUID.randomUUID();
        Workflow wf = workflow(Map.of("type", "schedule", "objectKey", "contract"), null,
                Map.of("type", "create_reminder", "title", "Primo", "dueField", "endDate"),
                Map.of("type", "create_reminder", "title", "Secondo", "dueField", "endDate"));
        wf.setConditions(Map.of("field", "title", "op", "eq", "value", name));
        workflows.save(wf);
        Record contract = record("contract", owner, "title", name, "endDate", LocalDate.now().plusDays(20).toString());

        here().runScheduled(wf.getId());
        jdbc.update("DELETE FROM record WHERE title = 'Secondo' AND data ->> 'sourceId' = ?", contract.getId().toString());
        here().runScheduled(wf.getId());
        assertThat(bornFrom(contract, "sourceAction")).containsExactlyInAnyOrder("0", "1");

        // quelli creati prima dell'aggiornamento non dicono quale azione: nessun doppione
        jdbc.update("UPDATE record SET data = data - 'sourceAction' WHERE data ->> 'sourceId' = ?", contract.getId().toString());
        here().runScheduled(wf.getId());
        assertThat(bornFrom(contract, "sourceId")).hasSize(2);
    }

    @Test
    void aRunWithEveryActionSkippedSaysSoInWords() throws Exception {
        String name = "Saltata " + UUID.randomUUID();
        Workflow wf = workflow(Map.of("type", "record.created", "objectKey", "company"), name,
                Map.of("type", "send_email", "to", ""));
        company(name);
        finished(wf);

        String body = mvc.perform(get("/api/workflows/{id}", wf.getId()).with(as(owner))).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(body, "$.runs[0].status")).isEqualTo("SKIPPED");
        assertThat(JsonPath.<String>read(body, "$.runs[0].skippedReason")).isEqualTo("Manca l'indirizzo a cui scrivere.");
        assertThat(JsonPath.<String>read(body, "$.runs[0].skippedType")).isNull();
    }

    @Test
    void aRenewalSwitchedOffByTheProgramExplainsItselfUntilItIsSwitchedOn() throws Exception {
        Workflow wf = workflow(Map.of("type", "schedule", "cron", "0 7 * * *"), null);
        wf.setActive(false);
        wf.setOffCode("WORKFLOW_RENEWAL_OFF");
        workflows.save(wf);

        String body = mvc.perform(get("/api/workflows/{id}", wf.getId()).with(as(owner))).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(body, "$.workflow.offNotice")).contains("riaccendila");

        mvc.perform(patch("/api/workflows/{id}", wf.getId()).with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"isActive\":true}")).andExpect(status().isOk());
        assertThat(workflows.findById(wf.getId()).orElseThrow().getOffCode()).isNull();
    }

    @Test
    void anInvalidOrMissingCronIsRefusedOnSave() throws Exception {
        String valid = "{\"name\":\"Prova orario\",\"trigger\":{\"type\":\"schedule\",\"cron\":\"0 7 * * *\"}}";
        MockHttpServletResponse created = mvc.perform(post("/api/workflows").with(as(owner))
                .contentType(MediaType.APPLICATION_JSON).content(valid)).andReturn().getResponse();
        assertThat(created.getStatus()).isEqualTo(200);
        UUID id = UUID.fromString(JsonPath.read(created.getContentAsString(), "$.id"));
        mine.add(workflows.findById(id).orElseThrow());

        for (String body : List.of(
                "{\"name\":\"Senza orario\",\"trigger\":{\"type\":\"schedule\"}}",
                "{\"name\":\"Orario vuoto\",\"trigger\":{\"type\":\"schedule\",\"cron\":\"  \"}}",
                "{\"name\":\"Orario storto\",\"trigger\":{\"type\":\"schedule\",\"cron\":\"ogni mattina\"}}")) {
            MockHttpServletResponse refused = mvc.perform(post("/api/workflows").with(as(owner))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
            assertThat(refused.getStatus()).isEqualTo(400);
            assertThat(JsonPath.<String>read(refused.getContentAsString(), "$.code")).isEqualTo("WORKFLOW_CRON_INVALID");
            assertThat(JsonPath.<String>read(refused.getContentAsString(), "$.message"))
                    .isEqualTo("L'orario di questa automazione non è valido: non partirà.");
        }

        for (String trigger : List.of("{\"type\":\"schedule\"}", "{\"type\":\"schedule\",\"cron\":\"ogni mattina\"}")) {
            MockHttpServletResponse refused = mvc.perform(patch("/api/workflows/{id}", id).with(as(owner))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"trigger\":" + trigger + "}")).andReturn().getResponse();
            assertThat(refused.getStatus()).isEqualTo(400);
            assertThat(JsonPath.<String>read(refused.getContentAsString(), "$.code")).isEqualTo("WORKFLOW_CRON_INVALID");
            assertThat(workflows.findById(id).orElseThrow().getTrigger()).containsEntry("cron", "0 7 * * *");
        }

        MockHttpServletResponse updated = mvc.perform(patch("/api/workflows/{id}", id).with(as(owner))
                .contentType(MediaType.APPLICATION_JSON).content("{\"trigger\":{\"type\":\"schedule\",\"cron\":\"30 8 * * 1-5\"}}"))
                .andReturn().getResponse();
        assertThat(updated.getStatus()).isEqualTo(200);
        assertThat(JsonPath.<String>read(updated.getContentAsString(), "$.cronError")).isNull();
        assertThat(JsonPath.<String>read(updated.getContentAsString(), "$.trigger.cron")).isEqualTo("30 8 * * 1-5");
    }
}
