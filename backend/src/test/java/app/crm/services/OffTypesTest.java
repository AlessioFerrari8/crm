package app.crm.services;

import app.crm.dtos.WorkflowRunView;
import app.crm.authz.AbstractAuthzTest;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.entities.Workflow;
import app.crm.entities.WorkflowRun;
import app.crm.entities.WorkflowRunStatus;
import app.crm.modules.ModuleService;
import app.crm.modules.AppModuleRepository;
import app.crm.repositories.WorkflowRepository;
import app.crm.repositories.WorkflowRunRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// le automazioni davanti a un tipo spento
class OffTypesTest extends AbstractAuthzTest {

    @Autowired private WorkflowRepository workflows;
    @Autowired private WorkflowRunRepository runs;
    @Autowired private WorkflowRunner runner;
    @Autowired private WorkflowEngine engine;
    @Autowired private RecordWriter writer;
    @Autowired private ModuleService modules;
    @Autowired private AppModuleRepository rows;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private WorkflowRunViews views;

    private final List<Workflow> mine = new ArrayList<>();
    private User admin;

    @BeforeEach
    void anAdministrator() {
        admin = user(systemRole("admin"));
    }

    @AfterEach
    void everythingOnAgain() {
        for (Workflow wf : mine) {
            jdbc.update("DELETE FROM workflow_run WHERE workflow_id = ?", wf.getId());
            workflows.deleteById(wf.getId());
        }
        rows.deleteAll();
        modules.refresh();
    }

    private void switchOffProjects() throws Exception {
        mvc.perform(put("/api/modules/projects").with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isOk());
    }

    private Workflow workflow(Map<String, Object> trigger, Map<String, Object> action) {
        Workflow wf = new Workflow();
        wf.setName("Prova");
        wf.setActive(true);
        wf.setTrigger(trigger);
        wf.setConditions(Map.of("field", "name", "op", "contains", "value", "Spento"));
        wf.setActions(List.of(action));
        mine.add(workflows.save(wf));
        return wf;
    }

    private static Map<String, Object> notes() {
        return Map.of("type", "update_record", "set", Map.of("name", "Toccato"));
    }

    private List<WorkflowRun> runsOf(Workflow wf) {
        return runs.findTop20ByWorkflow_IdOrderByStartedAtDesc(wf.getId());
    }

    // senza il proxy @Async: si lavora in questo thread
    private WorkflowRun execute(Workflow wf, Record record) {
        WorkflowRun run = new WorkflowRun();
        run.setWorkflow(wf);
        run.setStatus(WorkflowRunStatus.PENDING);
        run.setJob(new WorkflowJob(record.getId(), false, WorkflowChain.from(WriteOrigin.USER), null, null));
        run.setStartedAt(Instant.now());
        UUID id = runs.save(run).getId();
        WorkflowRunner here = AopTestUtils.getUltimateTargetObject(runner);
        here.run(new WorkflowRunner.Queued(id));
        return runs.findById(id).orElseThrow();
    }

    @Test
    void nothingStartsForATypeThatIsOff() throws Exception {
        Workflow wf = workflow(Map.of("type", "record.updated", "objectKey", "project"), notes());
        Record project = record("project", admin, "name", "Spento eventi");
        switchOffProjects();

        engine.runManual(wf.getId(), project.getId());
        tx.executeWithoutResult(s -> writer.update(actor(admin), records.findWithTypeById(project.getId()).orElseThrow(),
                Map.of("name", "Spento cambiato"), new WriteOptions(null, null, null, null, WriteOrigin.SYSTEM, true)));

        assertThat(runsOf(wf)).isEmpty();
    }

    @Test
    void aRunQueuedBeforeTheSwitchDoesNotAct() throws Exception {
        Workflow wf = workflow(Map.of("type", "record.updated", "objectKey", "project"), notes());
        Record project = record("project", admin, "name", "Spento in coda");
        switchOffProjects();

        WorkflowRun run = execute(wf, project);

        assertThat(reload(project).getData()).containsEntry("name", "Spento in coda");
        assertThat(run.getStatus()).isEqualTo(WorkflowRunStatus.SUCCESS);
        assertThat(run.getSteps()).singleElement().asString().contains("skipped");
    }

    @Test
    void anActionOnATypeThatIsOffIsSkipped() throws Exception {
        String name = "Spento nato " + UUID.randomUUID();
        Workflow wf = workflow(Map.of("type", "record.updated", "objectKey", "company"),
                Map.of("type", "create_record", "objectKey", "project", "map", Map.of("name", name)));
        Record company = record("company", admin, "name", "Spento azienda");
        switchOffProjects();

        WorkflowRun run = execute(wf, company);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM record WHERE title = ?", Integer.class, name)).isZero();
        assertThat(run.getSteps()).singleElement().asString().contains("skipped");
        WorkflowRunView view = views.view(run);
        assertThat(view.status()).isEqualTo("SKIPPED");
        assertThat(view.skippedType()).isEqualTo("Progetto");
        assertThat(view.skippedReason()).contains("\"Progetto\"").doesNotContain("project");
    }
}
