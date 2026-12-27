package it.northleap.backend.services;

import it.northleap.backend.dtos.FilterGroup;
import it.northleap.backend.entities.ApiKey;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.Record;
import it.northleap.backend.exceptions.RbacDeniedException;
import it.northleap.backend.repositories.ApiKeyRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class McpToolsTest {

    @Mock private ApiKeyRepository apiKeyRepository;
    @Mock private RecordsService recordsService;

    private McpTools tools;
    private final Actor key = new Actor(UUID.randomUUID(), ActorType.APIKEY, null, List.of());

    @BeforeEach
    void setUp() {
        tools = new McpTools(null, null, recordsService, null, null, null, apiKeyRepository, null);
    }

    // un operatore sconosciuto viene scartato in silenzio, cioè la ricerca torna TUTTI i record: la descrizione che il
    // modello legge deve nominare solo operatori veri
    @Test
    void gli_operatori_descritti_esistono_nel_compilatore() {
        keyWithWrite(true);
        String description = tools.definitions(key).stream().filter(t -> "search_records".equals(t.get("name")))
                .map(t -> String.valueOf(t.get("description"))).findFirst().orElseThrow();
        Matcher m = Pattern.compile("op fra ([^.]+)\\.").matcher(description);
        assertThat(m.find()).isTrue();

        for (String op : m.group(1).split(",\\s*")) {
            FilterGroup g = new FilterGroup();
            g.setCombinator("and");
            g.setConditions(List.of(Map.of("field", "title", "op", op, "value", "x")));
            assertThat(new RecordFilterCompiler().compileWhere(g, new ObjectType(), new ArrayList<>())).as(op).isNotNull();
        }
    }

    @Test
    void una_chiave_in_sola_lettura_non_vede_e_non_usa_i_tool_di_scrittura() {
        keyWithWrite(false);

        assertThat(toolNames()).contains("search_records", "get_record").doesNotContain("create_record", "update_record");
        assertThatThrownBy(() -> tools.call(key, "create_record", Map.of("objectKey", "lead", "data", Map.of())))
                .isInstanceOf(RbacDeniedException.class);
        assertThatThrownBy(() -> tools.call(key, "update_record", Map.of("recordId", UUID.randomUUID().toString(), "data", Map.of())))
                .isInstanceOf(RbacDeniedException.class);
        verifyNoInteractions(recordsService);
    }

    // mcp_write null = chiave creata prima che la colonna esistesse: continua a fare quello che faceva
    @Test
    void le_chiavi_gia_esistenti_continuano_a_scrivere() {
        keyWithWrite(null);
        Record created = new Record();
        created.setObjectType(new ObjectType());
        when(recordsService.create(eq(key), eq("lead"), any(), eq("mcp"))).thenReturn(created);

        assertThat(toolNames()).contains("create_record", "update_record");
        assertThat(tools.call(key, "create_record", Map.of("objectKey", "lead", "data", Map.of("name", "x")))).isNotNull();
    }

    private void keyWithWrite(Boolean write) {
        ApiKey k = new ApiKey();
        k.setMcpWrite(write);
        when(apiKeyRepository.findById(key.id())).thenReturn(Optional.of(k));
    }

    private List<Object> toolNames() {
        return tools.definitions(key).stream().map(t -> t.get("name")).toList();
    }
}
