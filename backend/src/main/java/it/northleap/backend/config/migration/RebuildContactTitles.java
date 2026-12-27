package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// i contatti si intitolavano con il solo nome: dieci "Marco" uguali in ogni elenco. Cambia solo il titolo che il programma
// aveva ricavato da sé (il primo campo di testo compilato), non quello scritto da altri
@Component
public class RebuildContactTitles implements DataMigration {

    @Override
    public String key() {
        return "rebuild-contact-titles";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 90;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.execute("""
                UPDATE record r SET title = left(concat_ws(' ', r.data ->> 'firstName', r.data ->> 'lastName'), 255)
                FROM object_type t
                WHERE t.id = r.object_type_id AND t.key = 'contact'
                  AND coalesce(r.data ->> 'firstName', '') <> '' AND coalesce(r.data ->> 'lastName', '') <> ''
                  AND concat(r.data ->> 'title', r.data ->> 'name', r.data ->> 'subject', r.data ->> 'number') = ''
                  AND r.title = (
                      SELECT r.data ->> f.key FROM field_def f
                      WHERE f.object_type_id = t.id AND f.type IN ('TEXT', 'VARCHAR')
                        AND coalesce(r.data ->> f.key, '') <> ''
                      ORDER BY f.sort_order LIMIT 1)
                """);
    }
}
