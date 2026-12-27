package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// segna le pagine generate che non sono più come il programma le aveva fatte: da qui in poi non si rigenerano. Le pagine
// dei tipi di sistema tornano protette, aggiungere un campo toglieva loro il segno e si potevano cancellare
@Component
public class ProtectCustomPages implements DataMigration {

    @Override
    public String key() {
        return "protect-custom-pages";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 50;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.update("""
                UPDATE page p SET customized = true FROM object_type t
                WHERE t.id = p.object_type_id AND p.is_generated AND (
                    (p.type = 'DETAIL' AND (p.label <> t.label
                        OR p.layout IS DISTINCT FROM '{"sections": ["fields", "relations", "timeline"]}'::jsonb))
                    OR (p.type = 'LIST' AND (p.label <> t.plural_label
                        OR p.layout IS DISTINCT FROM jsonb_build_object('columns', (
                            SELECT coalesce(jsonb_agg(c.key ORDER BY c.sort_order), '[]'::jsonb)
                            FROM (SELECT key, sort_order FROM field_def WHERE object_type_id = t.id
                                  ORDER BY sort_order LIMIT 5) c)))))
                """);
        jdbc.update("""
                UPDATE page p SET is_system = true FROM object_type t
                WHERE t.id = p.object_type_id AND t.is_system AND p.is_generated AND NOT p.is_system
                """);
    }
}
