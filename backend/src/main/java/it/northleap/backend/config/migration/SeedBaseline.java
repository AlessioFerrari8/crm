package it.northleap.backend.config.migration;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

// la fotografia di quello che i seeder creavano prima che tenessero memoria (vedi SeedLedger). È congelata: serve a
// distinguere una riga mai toccata da una cambiata dall'utente, e il seed di oggi non basta perché nel frattempo cambia
@Component
public class SeedBaseline {

    public record Field(String key, String label, String type, boolean required, List<Map<String, Object>> options) { }

    public record Type(String key, String label, String plural, String icon, String color, List<Field> fields) { }

    // workflows e reports: chiave stabile -> nome. records: tipo -> titoli
    private record Content(List<Type> types, Map<String, String> workflows, Map<String, String> reports,
                           List<String> pdfTemplates, Map<String, List<String>> records) { }

    private final Content content;

    public SeedBaseline(ObjectMapper objectMapper) throws IOException {
        try (InputStream in = new ClassPathResource("migration/seed-baseline.json").getInputStream()) {
            content = objectMapper.readValue(in, Content.class);
        }
    }

    public List<Type> types() {
        return content.types();
    }

    public Map<String, String> workflows() {
        return content.workflows();
    }

    public Map<String, String> reports() {
        return content.reports();
    }

    public List<String> pdfTemplates() {
        return content.pdfTemplates();
    }

    public Map<String, List<String>> records() {
        return content.records();
    }

    // su questo database è già partita l'ultima versione senza memoria? Lo dicono i campi che ha aggiunto per ultimi.
    // Quella versione rimetteva a ogni avvio tutto ciò che mancava: se qui manca un campo, l'ha tolto l'utente
    public boolean fullySeeded(JdbcTemplate jdbc) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM field_def f JOIN object_type t ON t.id = f.object_type_id
                WHERE t.key = 'calendar_event' AND f.key IN ('allDay', 'description', 'calendarAccount'))
                """, Boolean.class));
    }
}
