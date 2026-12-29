package app.crm.services;

import app.crm.AbstractIntegrationTest;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.Record;
import app.crm.entities.Workflow;
import app.crm.entities.WorkflowRun;
import app.crm.repositories.RecordRepository;
import app.crm.repositories.RoleRepository;
import app.crm.repositories.WorkflowRepository;
import app.crm.repositories.WorkflowRunRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

// Il giro vero: tool MCP -> RecordsService -> evento -> WorkflowEngine -> azione. Un testo letto dal modello (una mail, un
// form pubblico) può contenere istruzioni di terzi: scrivere un record non deve bastare a spedire dati fuori dal CRM
class McpWorkflowTest extends AbstractIntegrationTest {

    @Autowired private McpTools mcpTools;
    @Autowired private RecordsService recordsService;
    @Autowired private RecordRepository recordRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private WorkflowRepository workflowRepository;
    @Autowired private WorkflowRunRepository workflowRunRepository;
    @Autowired private TransactionTemplate tx;

    private Workflow workflow;
    private Actor actor;

    @BeforeEach
    void seed() {
        actor = new Actor(UUID.randomUUID(), ActorType.USER, "u@example.test",
                List.of(roleRepository.findByKey("owner").orElseThrow().getId()));
        workflow = new Workflow();
        workflow.setName("Avvisa fuori");
        workflow.setActive(true);
        workflow.setTrigger(Map.of("type", "record.created", "objectKey", "company"));
        workflow.setActions(List.of(
                Map.of("type", "send_email", "to", "fuori@example.test", "html", "{{record.name}}"),
                Map.of("type", "send_webhook", "url", "http://169.254.169.254/"),
                Map.of("type", "update_record", "set", Map.of("notes", "visto dal workflow"))));
        workflowRepository.save(workflow);
    }

    @AfterEach
    void cleanup() {
        tx.executeWithoutResult(s -> {
            workflowRunRepository.deleteAll(runs(workflow));
            workflowRepository.deleteById(workflow.getId());
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void un_record_creato_da_mcp_fa_partire_il_workflow_ma_non_gli_invii() {
        Map<String, Object> created = (Map<String, Object>) mcpTools.call(actor, "create_record",
                Map.of("objectKey", "company", "data", Map.of("name", "Acme da MCP")));

        List<Map<String, Object>> steps = steps();
        assertThat(steps).hasSize(3);
        assertThat(String.valueOf(steps.get(0).get("result"))).contains("WORKFLOW_SKIP_ASSISTANT");
        assertThat(String.valueOf(steps.get(1).get("result"))).contains("WORKFLOW_SKIP_ASSISTANT");
        // le azioni interne restano: il workflow serve ancora
        Record saved = recordRepository.findById((UUID) created.get("id")).orElseThrow();
        assertThat(saved.getData()).containsEntry("notes", "visto dal workflow");
    }

    @Test
    void lo_stesso_record_creato_dal_crm_tenta_gli_invii() {
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(new LinkedHashMap<>(Map.of("name", "Acme dal CRM")));
        recordsService.create(actor, "company", dto, null);

        assertThat(steps().toString()).doesNotContain("WORKFLOW_SKIP_ASSISTANT");
    }

    // il workflow aggiorna l'azienda, un secondo reagisce a quell'aggiornamento: anche lui è partito da un assistente
    @Test
    void anAutomationStartedByAnotherOneIsStillBlocked() {
        Workflow second = new Workflow();
        second.setName("Avvisa fuori, dopo");
        second.setActive(true);
        second.setTrigger(Map.of("type", "field.changed", "objectKey", "company", "field", "notes"));
        second.setActions(List.of(Map.of("type", "send_webhook", "url", "http://169.254.169.254/")));
        workflowRepository.save(second);
        try {
            mcpTools.call(actor, "create_record", Map.of("objectKey", "company", "data", Map.of("name", "Catena da MCP")));
            assertThat(String.valueOf(finished(second).getSteps().getFirst().get("result"))).contains("WORKFLOW_SKIP_ASSISTANT");
        } finally {
            steps();
            tx.executeWithoutResult(s -> {
                workflowRunRepository.deleteAll(runs(second));
                workflowRepository.deleteById(second.getId());
            });
        }
    }

    private List<Map<String, Object>> steps() {
        return finished(workflow).getSteps();
    }

    // il workflow parte dopo il salvataggio, in un altro thread
    private WorkflowRun finished(Workflow wf) {
        await().atMost(Duration.ofSeconds(10)).until(() -> runs(wf).stream().anyMatch(r -> r.getFinishedAt() != null));
        return runs(wf).getFirst();
    }

    private List<WorkflowRun> runs(Workflow wf) {
        return workflowRunRepository.findTop20ByWorkflow_IdOrderByStartedAtDesc(wf.getId());
    }
}
