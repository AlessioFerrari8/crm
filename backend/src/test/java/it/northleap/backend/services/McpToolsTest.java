package it.northleap.backend.services;

import it.northleap.backend.dtos.FilterGroup;
import it.northleap.backend.entities.ObjectType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class McpToolsTest {

    private final McpTools tools = new McpTools(null, null, null, null, null, null);

    // un operatore sconosciuto viene scartato in silenzio, cioè la ricerca torna TUTTI i record: la descrizione che il
    // modello legge deve nominare solo operatori veri
    @Test
    void gli_operatori_descritti_esistono_nel_compilatore() {
        String description = tools.definitions().stream().filter(t -> "search_records".equals(t.get("name")))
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
}
