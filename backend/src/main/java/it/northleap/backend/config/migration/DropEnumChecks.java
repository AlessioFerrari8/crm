package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// Hibernate mette un CHECK con l'elenco dei valori su ogni colonna enum, e ddl-auto=update non lo allarga mai: un valore
// nuovo passerebbe sui database nuovi e verrebbe rifiutato proprio su quelli già in uso
@Component
public class DropEnumChecks implements DataMigration {

    // CHECK (((type)::text = ANY ((ARRAY['LIST'::character varying, ...])::text[])))
    private static final String LITERAL = "'([^']|'')*'::(character varying|text)";
    private static final String LIST_OF_LITERALS = "^CHECK \\(\\(\\(\\S+\\)::text = (ANY \\(\\(ARRAY\\["
            + LITERAL + "(, " + LITERAL + ")*\\]\\)::text\\[\\]\\)|" + LITERAL + ")\\)\\)$";

    @Override
    public String key() {
        return "drop-enum-checks";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.queryForList("""
                SELECT format('ALTER TABLE %s DROP CONSTRAINT %I', c.conrelid::regclass, c.conname)
                FROM pg_constraint c
                JOIN pg_class r ON r.oid = c.conrelid
                JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
                WHERE c.contype = 'c' AND r.relnamespace = current_schema()::regnamespace
                  AND array_length(c.conkey, 1) = 1
                  AND c.conname LIKE r.relname || '_' || a.attname || '_check%'
                  AND pg_get_constraintdef(c.oid) ~ ?
                """, String.class, LIST_OF_LITERALS).forEach(jdbc::execute);
    }
}
