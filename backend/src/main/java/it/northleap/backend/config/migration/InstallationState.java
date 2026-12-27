package it.northleap.backend.config.migration;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// l'unica definizione di "installazione già in uso": all'avvio, prima dei seeder, c'era un workspace configurato. Contare
// i record non funziona, perché aliquote e modalità di pagamento ci sono anche su un database vuoto.
// La usa chi scrive una migrazione che si comporta in modo diverso su un database nuovo
@Component
@RequiredArgsConstructor
public class InstallationState {

    private final JdbcTemplate jdbc;

    private Boolean existing;

    // si legge una volta sola, la prima da DataMigrationRunner: chi configura il workspace dopo l'avvio non la cambia
    public synchronized boolean existing() {
        if (existing == null) {
            existing = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM workspace WHERE onboarded)", Boolean.class);
        }
        return existing;
    }
}
