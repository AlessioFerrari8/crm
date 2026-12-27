package it.northleap.backend.config.migration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
public class DataMigrationRunner {

    private final List<DataMigration> migrations;
    private final JdbcTemplate jdbc;
    private final InstallationState state;
    private final TransactionTemplate transaction;

    public DataMigrationRunner(List<DataMigration> migrations, JdbcTemplate jdbc, InstallationState state,
                               PlatformTransactionManager transactions) {
        this.migrations = migrations.stream()
                .sorted(Comparator.comparingInt(DataMigration::order).thenComparing(DataMigration::key))
                .toList();
        this.jdbc = jdbc;
        this.state = state;
        this.transaction = new TransactionTemplate(transactions);

        // due con la stessa chiave: la seconda non girerebbe mai, in silenzio
        Set<String> keys = new HashSet<>();
        migrations.stream().map(DataMigration::key).filter(k -> !keys.add(k)).findFirst().ifPresent(k -> {
            throw new IllegalStateException("Data migration declared twice: " + k);
        });
    }

    public void run(Phase phase) {
        // letto adesso, anche se nessuna migrazione lo chiede: dopo, il workspace potrebbe essere già configurato
        state.existing();
        migrations.stream().filter(m -> m.phase() == phase).forEach(this::runOnce);
    }

    private void runOnce(DataMigration migration) {
        try {
            transaction.executeWithoutResult(status -> {
                // la riga si scrive prima del lavoro: una seconda istanza che parte insieme aspetta qui, e poi salta
                int added = jdbc.update("INSERT INTO data_migration (key, applied_at) VALUES (?, now()) "
                        + "ON CONFLICT (key) DO NOTHING", migration.key());
                if (added == 0) return;
                migration.run(jdbc, state);
                log.info("Data migration applied: {}", migration.key());
            });
        } catch (RuntimeException e) {
            throw new IllegalStateException("Data migration '" + migration.key() + "' failed and was rolled back. "
                    + "The application does not start on half-updated data: " + e.getMessage(), e);
        }
    }
}
