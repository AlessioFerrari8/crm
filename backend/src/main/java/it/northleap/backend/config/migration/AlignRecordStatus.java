package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// lo stato sta in due posti, la colonna e il campo dentro data, e diverse strade scrivevano solo la colonna: al primo
// salvataggio lo stato si ricalcola da data e il ticket riaperto si richiudeva da solo. Qui i due tornano uguali
@Component
public class AlignRecordStatus implements DataMigration {

    @Override
    public String key() {
        return "align-record-status";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 70;
    }

    // il campo di stato del tipo, scelto come fa RecordStatus: il primo STATUS, o quello che si chiama status
    private static final String STATUS_FIELD = """
            WITH status_field AS (
                SELECT DISTINCT ON (f.object_type_id) f.object_type_id, t.key AS type, f.key, f.options
                FROM field_def f JOIN object_type t ON t.id = f.object_type_id
                WHERE f.type = 'STATUS' OR f.key = 'status'
                ORDER BY f.object_type_id, (f.type = 'STATUS') DESC, f.sort_order)
            """;

    @Override
    public void run(JdbcTemplate jdbc) {
        // qui ha ragione la colonna: il link mandato al cliente, la sua accettazione e la risposta che riapre un ticket
        // scrivevano soltanto lei, dopo l'ultimo salvataggio di data
        jdbc.execute(STATUS_FIELD + """
                UPDATE record r SET data = jsonb_set(r.data, ARRAY[s.key], to_jsonb(r.status))
                FROM status_field s
                WHERE s.object_type_id = r.object_type_id AND r.data ->> s.key IS DISTINCT FROM r.status AND (
                    (s.type = 'quote' AND r.status = 'accepted' AND coalesce(r.data ->> 'acceptedAt', '') <> '')
                    OR (s.type = 'quote' AND r.status = 'sent' AND coalesce(r.data ->> 'sentAt', '') <> ''
                        AND coalesce(r.data ->> s.key, 'draft') = 'draft')
                    OR (s.type = 'ticket' AND r.status = 'open' AND r.data ->> s.key IN ('pending', 'resolved', 'closed')))
                """);
        jdbc.execute(STATUS_FIELD + """
                UPDATE record r SET status = r.data ->> s.key
                FROM status_field s
                WHERE s.object_type_id = r.object_type_id AND coalesce(r.data ->> s.key, '') <> ''
                  AND r.status IS DISTINCT FROM r.data ->> s.key
                """);
        // uno stato fuori dall'elenco non si copia: in data farebbe fallire ogni salvataggio successivo
        jdbc.execute(STATUS_FIELD + """
                UPDATE record r SET data = jsonb_set(r.data, ARRAY[s.key], to_jsonb(r.status))
                FROM status_field s
                WHERE s.object_type_id = r.object_type_id AND coalesce(r.data ->> s.key, '') = ''
                  AND coalesce(r.status, '') <> ''
                  AND (coalesce(s.options, '[]') = '[]'
                       OR s.options @> jsonb_build_array(jsonb_build_object('value', r.status)))
                """);
    }
}
