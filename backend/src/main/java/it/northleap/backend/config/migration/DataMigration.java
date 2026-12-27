package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;

// un cambio una tantum ai dati già presenti: chi ne ha bisogno registra un bean. Gira una volta sola per database, in
// una transazione sua, e se fallisce l'avvio si ferma. Regole: tocca solo le righe che l'utente non ha cambiato, e non
// legge le entità ma l'SQL, perché fra un anno le entità saranno diverse e questa deve ancora fare la stessa cosa
public interface DataMigration {

    // non si cambia più dopo il rilascio: è quello che resta scritto in data_migration
    String key();

    Phase phase();

    int order();

    // si scrive uno dei due: quello con state serve solo a chi tratta diversamente un'installazione già in uso
    default void run(JdbcTemplate jdbc, InstallationState state) {
        run(jdbc);
    }

    default void run(JdbcTemplate jdbc) {
        throw new UnsupportedOperationException("Data migration without a run method: " + key());
    }
}
