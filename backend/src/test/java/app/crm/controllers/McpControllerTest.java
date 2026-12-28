package app.crm.controllers;

import app.crm.exceptions.ApiException;
import app.crm.exceptions.BadRequestException;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import app.crm.services.McpTools;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class McpControllerTest {

    @Mock
    private McpTools tools;

    private McpController controller;
    private final Actor actor = new Actor(UUID.randomUUID(), ActorType.APIKEY, null, List.of());

    @BeforeEach
    void setUp() throws IOException {
        controller = new McpController(tools, JsonMapper.builder().build(), new Messages(), new RequestLanguage(null));
        ReflectionTestUtils.setField(controller, "appName", "Test CRM");
        ReflectionTestUtils.setField(controller, "allowedOrigins", List.of("http://localhost:4200"));
    }

    @Test
    void un_errore_del_tool_torna_in_content_con_isError() {
        when(tools.call(any(), eq("get_record"), any())).thenThrow(new BadRequestException("`recordId` non e' un UUID valido"));

        Map<String, Object> result = callTool("get_record");

        assertThat(result).containsEntry("isError", true).containsKey("content");
        assertThat(text(result)).isEqualTo("`recordId` non e' un UUID valido");
    }

    @Test
    void un_errore_con_codice_torna_come_frase() {
        when(tools.call(any(), any(), any())).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "RECORD_NOT_FOUND"));

        assertThat(text(callTool("get_record"))).isEqualTo("Record non trovato.");
    }

    // il messaggio di un'eccezione imprevista può contenere SQL, host interni o valori di altri record
    @Test
    void un_errore_imprevisto_non_espone_il_dettaglio() {
        when(tools.call(any(), any(), any())).thenThrow(new IllegalStateException("jdbc:postgresql://postgres-db:5432 rifiutata"));

        Map<String, Object> result = callTool("run_report");

        assertThat(result).containsEntry("isError", true);
        assertThat(text(result)).doesNotContain("postgres-db").isNotBlank();
    }

    @Test
    @SuppressWarnings("unchecked")
    void le_sessioni_scadute_si_ripuliscono_a_ogni_initialize() {
        Map<String, Instant> sessions = (Map<String, Instant>) ReflectionTestUtils.getField(controller, "sessions");
        sessions.put("vecchia", Instant.now().minus(Duration.ofHours(9)));
        sessions.put("viva", Instant.now().minus(Duration.ofHours(1)));

        String fresh = initialize();

        assertThat(sessions).containsOnlyKeys("viva", fresh);
    }

    private String initialize() {
        ResponseEntity<Map<String, Object>> res = controller.handle(actor, null, null, Map.of("jsonrpc", "2.0", "id", 1, "method", "initialize"));
        return res.getHeaders().getFirst("Mcp-Session-Id");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> callTool(String name) {
        ResponseEntity<Map<String, Object>> res = controller.handle(actor, initialize(), null, Map.of("jsonrpc", "2.0", "id", 2,
                "method", "tools/call", "params", Map.of("name", name, "arguments", Map.of())));
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        return (Map<String, Object>) res.getBody().get("result");
    }

    @SuppressWarnings("unchecked")
    private static String text(Map<String, Object> result) {
        return String.valueOf(((List<Map<String, Object>>) result.get("content")).getFirst().get("text"));
    }
}
