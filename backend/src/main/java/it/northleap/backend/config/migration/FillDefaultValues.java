package it.northleap.backend.config.migration;

import it.northleap.backend.config.FieldSpec;
import it.northleap.backend.config.ObjectSpec;
import it.northleap.backend.config.ObjectTypeSeeder;
import it.northleap.backend.entities.FieldType;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// il valore di partenza anche ai campi che l'utente ha rinominato o spostato, e che ApplySeededLook quindi lascia stare:
// senza, un contatto creato da una mail o da un'importazione verrebbe rifiutato perché manca il tipo
@Component
@RequiredArgsConstructor
public class FillDefaultValues implements DataMigration {

    private final ObjectTypeSeeder seeder;

    @Override
    public String key() {
        return "fill-default-values";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 35;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        // lo stato parte dalla prima opzione che ha oggi, nell'ordine scelto dall'utente
        jdbc.update("""
                UPDATE field_def f SET default_value = f.options -> 0 -> 'value'
                FROM object_type t
                WHERE t.id = f.object_type_id AND t.is_system AND f.type = 'STATUS' AND f.default_value IS NULL
                  AND jsonb_typeof(f.options -> 0 -> 'value') = 'string'
                """);
        for (ObjectSpec spec : seeder.specs()) {
            for (FieldSpec field : spec.fields()) {
                if (field.type() != FieldType.SELECT || field.defaultValue() == null) continue;
                jdbc.update("""
                        UPDATE field_def f SET default_value = to_jsonb(?::text)
                        FROM object_type t
                        WHERE t.id = f.object_type_id AND t.key = ? AND t.is_system AND f.key = ? AND f.type = 'SELECT'
                          AND f.default_value IS NULL
                          AND f.options @> jsonb_build_array(jsonb_build_object('value', ?::text))
                        """, field.defaultValue(), spec.key(), field.key(), field.defaultValue());
            }
        }
    }
}
