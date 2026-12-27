package it.northleap.backend.services;

import it.northleap.backend.AbstractIntegrationTest;
import it.northleap.backend.dtos.UpsertRecordDto;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.Workflow;
import it.northleap.backend.entities.WorkflowRun;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.repositories.RoleRepository;
import it.northleap.backend.repositories.WorkflowRepository;
import it.northleap.backend.repositories.WorkflowRunRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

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
            workflowRunRepository.deleteAll(runs());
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
        assertThat(String.valueOf(steps.get(0).get("result"))).contains("MCP");
        assertThat(String.valueOf(steps.get(1).get("result"))).contains("MCP");
        // le azioni interne restano: il workflow serve ancora
        Record saved = recordRepository.findById((UUID) created.get("id")).orElseThrow();
        assertThat(saved.getData()).containsEntry("notes", "visto dal workflow");
    }

    @Test
    void lo_stesso_record_creato_dal_crm_tenta_gli_invii() {
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(new LinkedHashMap<>(Map.of("name", "Acme dal CRM")));
        recordsService.create(actor, "company", dto, null);

        assertThat(steps().toString()).doesNotContain("MCP");
    }

    private List<Map<String, Object>> steps() {
        return runs().getFirst().getSteps();
    }

    private List<WorkflowRun> runs() {
        return workflowRunRepository.findTop20ByWorkflow_IdOrderByStartedAtDesc(workflow.getId());
    }
}
