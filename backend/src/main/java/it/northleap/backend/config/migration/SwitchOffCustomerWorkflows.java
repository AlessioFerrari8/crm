package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// le automazioni nate accese che scrivono ai clienti o creano documenti da sole: ogni contatto nuovo, anche importato da
// un file, riceveva un'email vera con dentro "Template: welcome". Si spengono solo se sono ancora come erano nate, e
// l'utente può riaccenderle
@Component
public class SwitchOffCustomerWorkflows implements DataMigration {

    @Override
    public String key() {
        return "switch-off-customer-workflows";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 60;
    }

    // l'email di benvenuto si riconosce da cosa fa e non dall'oggetto, che negli anni è cambiato con il nome del prodotto.
    // Con un testo proprio (html) l'ha scritta l'utente, e resta accesa
    private static final String WELCOME = """
            UPDATE workflow SET is_active = false
            WHERE is_active AND name = 'Benvenuto nuovo contatto' AND coalesce(graph -> 'nodes', '[]') = '[]'
              AND trigger = '{"type": "record.created", "objectKey": "contact"}'
              AND 1 = (SELECT count(*) FROM jsonb_array_elements(actions) a WHERE a ->> 'type' = 'send_email')
              AND 1 = (SELECT count(*) FROM jsonb_array_elements(actions) a
                       WHERE a ->> 'type' = 'send_email' AND a ->> 'template' = 'welcome' AND NOT jsonb_exists(a, 'html'))
            """;

    private static final String UNCHANGED = """
            UPDATE workflow SET is_active = false
            WHERE is_active AND name = ? AND coalesce(graph -> 'nodes', '[]') = '[]'
              AND trigger = ?::jsonb AND conditions = ?::jsonb AND actions = ?::jsonb
            """;

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.execute(WELCOME);
        jdbc.update(UNCHANGED, "Opportunità vinta → Progetto + Fattura",
                """
                {"type": "field.changed", "field": "stage", "objectKey": "opportunity"}""",
                """
                {"all": [{"op": "eq", "field": "stage", "value": "won"}]}""",
                """
                [{"type": "create_record", "objectKey": "project",
                  "map": {"name": "Progetto {{record.name}}", "status": "planned", "budget": "{{record.amount}}"}},
                 {"type": "create_record", "objectKey": "invoice",
                  "map": {"number": "FT-{{record.name}}", "amount": "{{record.amount}}", "status": "draft"}},
                 {"type": "notify_user", "target": "owner", "title": "Opportunità vinta: {{record.name}} 🎉"}]""");
        jdbc.update(UNCHANGED, "Preventivo accettato → Contratto",
                """
                {"type": "field.changed", "field": "status", "objectKey": "quote"}""",
                """
                {"all": [{"op": "eq", "field": "status", "value": "accepted"}]}""",
                """
                [{"type": "create_record", "objectKey": "contract",
                  "map": {"title": "Contratto {{record.number}}", "value": "{{record.total}}", "status": "active"}}]""");
    }
}
