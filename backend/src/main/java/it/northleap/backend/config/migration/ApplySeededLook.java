package it.northleap.backend.config.migration;

import it.northleap.backend.config.FieldSpec;
import it.northleap.backend.config.ObjectSpec;
import it.northleap.backend.config.ObjectTypeSeeder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

// colonne, campi nascosti, sola lettura, sezioni e valori di partenza dei campi seminati, che sui database già in uso non
// arriverebbero mai: il seeder crea i campi e poi non li tocca più. Cambia solo le righe identiche a come sono nate
@Component
@RequiredArgsConstructor
public class ApplySeededLook implements DataMigration {

    private final SeedBaseline baseline;
    private final ObjectTypeSeeder seeder;
    private final ObjectMapper objectMapper;

    @Override
    public String key() {
        return "apply-seeded-look";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        Map<String, ObjectSpec> specs = seeder.specs().stream()
                .collect(Collectors.toMap(ObjectSpec::key, Function.identity()));
        for (SeedBaseline.Type type : baseline.types()) {
            ObjectSpec spec = specs.get(type.key());
            if (spec == null) continue;
            Map<String, FieldSpec> fields = spec.fields().stream()
                    .collect(Collectors.toMap(FieldSpec::key, Function.identity()));
            // una colonna spenta a mano vuol dire che quell'elenco l'ha scelto l'utente: tutto intero, non campo per campo
            boolean ownColumns = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM field_def f JOIN object_type t ON t.id = f.object_type_id
                    WHERE t.key = ? AND f.origin = 'builtin' AND NOT f.show_in_list)
                    """, Boolean.class, type.key()));
            for (SeedBaseline.Field old : type.fields()) {
                FieldSpec now = fields.get(old.key());
                if (now != null) apply(jdbc, type.key(), old, now, ownColumns);
            }
        }
    }

    private void apply(JdbcTemplate jdbc, String type, SeedBaseline.Field old, FieldSpec now, boolean ownColumns) {
        jdbc.update("""
                UPDATE field_def f SET label = ?, is_hidden = ?, is_readonly = ?, section = ?, default_value = ?::jsonb,
                    show_in_list = CASE WHEN ? THEN show_in_list ELSE ? END
                FROM object_type t
                WHERE t.id = f.object_type_id AND t.key = ? AND f.key = ?
                  AND f.label = ? AND f.type = ? AND f.required = ? AND f.options IS NOT DISTINCT FROM ?::jsonb
                  AND NOT f.is_hidden AND NOT f.is_readonly AND NOT f.is_unique AND NOT f.is_indexed
                  AND f.is_filterable AND f.is_sortable AND f.width = 'full'
                  AND num_nonnulls(f.description, f.placeholder, f.section, f.default_value, f.pattern, f.icon,
                                   f.min, f.max, f.step) = 0
                """, now.label(), now.hidden(), now.readonly(), now.section(), json(now.defaultValue()),
                ownColumns, now.showInList(), type, old.key(),
                old.label(), old.type(), old.required(), json(old.options()));
    }

    private String json(Object value) {
        return value == null ? null : objectMapper.writeValueAsString(value);
    }
}
