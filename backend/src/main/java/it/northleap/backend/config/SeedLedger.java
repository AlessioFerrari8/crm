package it.northleap.backend.config;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

// la memoria dei seeder. Prima riconoscevano le proprie righe dal nome: bastava rinominarne o cancellarne una per
// ritrovarsela al riavvio successivo. Qui resta scritto che cosa è già stato creato, qualunque fine abbia fatto
@Component
@RequiredArgsConstructor
public class SeedLedger {

    private final JdbcTemplate jdbc;

    public static String field(String objectKey, String fieldKey) {
        return "field:" + objectKey + "." + fieldKey;
    }

    public static String option(String objectKey, String fieldKey, String value) {
        return "option:" + objectKey + "." + fieldKey + ":" + value;
    }

    public static String workflow(String seedKey) {
        return "workflow:" + seedKey;
    }

    public static String report(String seedKey) {
        return "report:" + seedKey;
    }

    public static String pdfTemplate(String seedKey) {
        return "pdf_template:" + seedKey;
    }

    public static String record(String objectKey, String title) {
        return "record:" + objectKey + ":" + title;
    }

    public Set<String> keys() {
        return new HashSet<>(jdbc.queryForList("SELECT key FROM seeded_item", String.class));
    }

    // false se c'era già
    public boolean add(String key) {
        return jdbc.update("INSERT INTO seeded_item (key, seeded_at) VALUES (?, now()) ON CONFLICT (key) DO NOTHING",
                key) == 1;
    }

    // riga creata e memoria nella stessa transazione: un avvio interrotto a metà non lascia né doppioni né buchi
    @Transactional
    public void once(String key, Runnable create) {
        if (add(key)) create.run();
    }
}
