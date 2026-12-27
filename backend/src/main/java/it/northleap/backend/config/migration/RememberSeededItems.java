package it.northleap.backend.config.migration;

import it.northleap.backend.config.ObjectSpec;
import it.northleap.backend.config.SeedLedger;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

// riempie la memoria dei seeder su un database nato quando non c'era, e segna chi ha creato che cosa. Da qui in poi una
// riga seminata si riconosce da seed_key, qualunque nome le abbia dato l'utente
@Component
@RequiredArgsConstructor
public class RememberSeededItems implements DataMigration {

    private final SeedBaseline baseline;
    private final SeedLedger ledger;

    @Override
    public String key() {
        return "remember-seeded-items";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        boolean full = baseline.fullySeeded(jdbc);

        jdbc.update("UPDATE object_type SET origin = 'custom' WHERE NOT is_system");
        jdbc.update("""
                UPDATE field_def f SET origin = 'custom' FROM object_type t
                WHERE t.id = f.object_type_id AND NOT t.is_system
                """);
        for (SeedBaseline.Type type : baseline.types()) {
            List<String> keys = type.fields().stream().map(SeedBaseline.Field::key).toList();
            jdbc.update("UPDATE object_type SET seed_hash = ? WHERE key = ? AND is_system",
                    ObjectSpec.seedHash(type.label(), type.plural(), type.icon(), type.color()), type.key());
            jdbc.update("""
                    UPDATE field_def f SET origin = 'custom' FROM object_type t
                    WHERE t.id = f.object_type_id AND t.key = ? AND t.is_system AND f.key <> ALL (?)
                    """, type.key(), keys.toArray(String[]::new));
            if (full) keys.forEach(k -> ledger.add(SeedLedger.field(type.key(), k)));
        }

        // un database più vecchio può non avere ancora i report: se la tabella è vuota si seminano, altrimenti quello
        // che manca è stato tolto o rinominato
        if (full || exists(jdbc, "SELECT 1 FROM workflow")) {
            baseline.workflows().forEach((key, name) -> {
                jdbc.update("UPDATE workflow SET seed_key = ? WHERE name = ?", key, name);
                ledger.add(SeedLedger.workflow(key));
            });
        }
        if (full || exists(jdbc, "SELECT 1 FROM report")) {
            baseline.reports().forEach((key, title) -> {
                jdbc.update("UPDATE report SET seed_key = ? WHERE title = ? AND owner_id IS NULL", key, title);
                ledger.add(SeedLedger.report(key));
            });
        }
        if (full || exists(jdbc, "SELECT 1 FROM pdf_template")) {
            jdbc.update("UPDATE pdf_template SET seed_key = key WHERE key = ANY (?)",
                    (Object) baseline.pdfTemplates().toArray(String[]::new));
            baseline.pdfTemplates().forEach(key -> ledger.add(SeedLedger.pdfTemplate(key)));
        }
        baseline.records().forEach((type, titles) -> {
            if (full || exists(jdbc,
                    "SELECT 1 FROM record r JOIN object_type t ON t.id = r.object_type_id WHERE t.key = ?", type)) {
                titles.forEach(title -> ledger.add(SeedLedger.record(type, title)));
            }
        });
    }

    private static boolean exists(JdbcTemplate jdbc, String query, Object... args) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (" + query + ")", Boolean.class, args));
    }
}
