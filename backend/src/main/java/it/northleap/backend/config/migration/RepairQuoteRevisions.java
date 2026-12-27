package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// le revisioni nascevano nello stato "created", che fra le opzioni non c'è, e con addosso l'accettazione del padre: non si
// potevano né salvare né modificare. Tornano bozze, e il padre diventa "Superato"
@Component
public class RepairQuoteRevisions implements DataMigration {

    @Override
    public String key() {
        return "repair-quote-revisions";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 80;
    }

    // chi quegli stati se li è aggiunti alle opzioni li usa davvero: non si toccano
    private static final String WHERE_INVALID = """
            WHERE r.object_type_id = (SELECT id FROM object_type WHERE key = 'quote') AND r.status = ?
              AND NOT EXISTS (SELECT 1 FROM field_def f WHERE f.object_type_id = r.object_type_id
                  AND f.key = 'status' AND f.options @> jsonb_build_array(jsonb_build_object('value', r.status)))
            """;

    @Override
    public void run(JdbcTemplate jdbc) {
        // una revisione già mandata al cliente ha un link suo, più giovane di lei: resta inviata, o il link muore.
        // Confronto fra testi ISO in UTC, che sono in ordine come le date
        jdbc.update("""
                UPDATE record r SET status = 'sent',
                    data = (r.data - '{acceptedAt,acceptNote,acceptIp}'::text[]) || '{"status": "sent"}'
                """ + WHERE_INVALID + """
                  AND coalesce(r.data ->> 'acceptToken', '') <> ''
                  AND r.data ->> 'sentAt' >= to_char(r.created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS')
                """, "created");
        jdbc.update("""
                UPDATE record r SET status = 'draft',
                    data = (r.data - '{acceptToken,sentAt,acceptedAt,acceptNote,acceptIp}'::text[]) || '{"status": "draft"}'
                """ + WHERE_INVALID, "created");
        jdbc.update("""
                UPDATE record r SET status = 'superseded', data = r.data || '{"status": "superseded"}'
                """ + WHERE_INVALID, "revised");
    }
}
