package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// lo stato del preventivo sostituito da una revisione, in coda alle opzioni che ci sono: quelle rinominate, colorate o
// aggiunte dall'utente restano come sono
@Component
public class AddSupersededQuoteStatus implements DataMigration {

    @Override
    public String key() {
        return "quote-superseded-status";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 40;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.update("""
                UPDATE field_def f SET options = f.options || '[{"value": "superseded", "label": "Superato"}]'::jsonb
                FROM object_type t
                WHERE t.id = f.object_type_id AND t.key = 'quote' AND f.key = 'status'
                  AND jsonb_typeof(f.options) = 'array' AND f.options <> '[]'::jsonb
                  AND NOT f.options @> '[{"value": "superseded"}]'::jsonb
                """);
    }
}
