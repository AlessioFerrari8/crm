package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// Hibernate mette un CHECK con l'elenco dei valori su ogni colonna enum, e ddl-auto=update non lo allarga mai: un valore
// nuovo passerebbe sui database nuovi e verrebbe rifiutato proprio su quelli già in uso
@Component
public class DropEnumChecks implements DataMigration {

    // via i valori ammessi e la punteggiatura, di un elenco generato resta solo "CHECK colonna =". Si confronta quello e
    // non il testo intero perché dopo un pg_dump e un ripristino lo stesso controllo è scritto in un altro modo. Un
    // CHECK messo a mano su altro (una lunghezza, un numero) lascia di più, e non si tocca
    private static final String VALUES = "'([^']|'')*'::(character varying|text)";
    private static final String PUNCTUATION = "::text(\\[\\])?|ANY|ARRAY|[()\\[\\], ]";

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
                  AND regexp_replace(regexp_replace(pg_get_constraintdef(c.oid), ?, '', 'g'), ?, '', 'g')
                      = 'CHECK' || quote_ident(a.attname) || '='
                """, String.class, VALUES, PUNCTUATION).forEach(jdbc::execute);
    }
}
