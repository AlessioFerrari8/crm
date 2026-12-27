package it.northleap.backend.config.migration;

import it.northleap.backend.AbstractIntegrationTest;
import it.northleap.backend.entities.Workspace;
import it.northleap.backend.repositories.WorkspaceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataMigrationRunnerTest extends AbstractIntegrationTest {

    private record Migration(String key, Phase phase, int order, Consumer<JdbcTemplate> work) implements DataMigration {
        @Override
        public void run(JdbcTemplate jdbc) {
            work.accept(jdbc);
        }
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private InstallationState state;
    @Autowired private WorkspaceRepository workspaces;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private List<DataMigration> migrations;

    private final List<String> done = new ArrayList<>();

    private DataMigrationRunner runner(DataMigration... list) {
        return new DataMigrationRunner(List.of(list), jdbc, state, transactions);
    }

    private Migration migration(String key, Phase phase, int order) {
        return new Migration(key, phase, order, j -> done.add(key));
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM data_migration WHERE key LIKE 'test-%'");
        jdbc.update("DELETE FROM seeded_item WHERE key LIKE 'test-%'");
    }

    @Test
    void eachRunsOnceInItsPhaseAndInOrder() {
        DataMigrationRunner runner = runner(migration("test-b", Phase.BEFORE_SEED, 2),
                migration("test-after", Phase.AFTER_SEED, 1), migration("test-a", Phase.BEFORE_SEED, 1));

        runner.run(Phase.BEFORE_SEED);
        runner.run(Phase.BEFORE_SEED);
        assertEquals(List.of("test-a", "test-b"), done);

        runner.run(Phase.AFTER_SEED);
        assertEquals(List.of("test-a", "test-b", "test-after"), done);
    }

    @Test
    void aFailureSaysWhichOneAndLeavesNothingBehind() {
        DataMigrationRunner runner = runner(new Migration("test-broken", Phase.BEFORE_SEED, 1, j -> {
            j.update("INSERT INTO seeded_item (key, seeded_at) VALUES ('test-half', now())");
            throw new IllegalStateException("bad row");
        }));

        String message = assertThrows(IllegalStateException.class, () -> runner.run(Phase.BEFORE_SEED)).getMessage();

        assertTrue(message.contains("test-broken") && message.contains("bad row"), message);
        assertEquals(0, jdbc.queryForObject("SELECT (SELECT count(*) FROM data_migration WHERE key LIKE 'test-%') "
                + "+ (SELECT count(*) FROM seeded_item WHERE key LIKE 'test-%')", Integer.class));
    }

    @Test
    void theSameKeyTwiceIsRefused() {
        assertThrows(IllegalStateException.class, () ->
                runner(migration("test-a", Phase.BEFORE_SEED, 1), migration("test-a", Phase.AFTER_SEED, 1)));
    }

    @Test
    void anEmptyDatabaseIsNotAnExistingInstallation() {
        assertFalse(state.existing());
        // letto all'avvio: chi configura il workspace dopo non lo cambia
        Workspace workspace = new Workspace();
        workspace.setName("test");
        workspace.setOnboarded(true);
        workspaces.save(workspace);
        try {
            assertFalse(state.existing());
            assertTrue(new InstallationState(jdbc).existing());
        } finally {
            workspaces.delete(workspace);
        }
    }

    // questo contesto è partito da un database vuoto: le migrazioni ci sono passate e hanno lasciato fare ai seeder
    @Test
    void onAnEmptyDatabaseEverythingIsMarkedAndSeeded() {
        List<String> applied = jdbc.queryForList("SELECT key FROM data_migration ORDER BY key", String.class);

        assertEquals(migrations.stream().map(DataMigration::key).sorted().toList(), applied);
        assertEquals(12, jdbc.queryForObject("SELECT count(*) FROM workflow WHERE seed_key IS NOT NULL", Integer.class));
        // i tipi creati da altri test nello stesso database non contano
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM field_def f JOIN object_type t ON t.id = f.object_type_id "
                + "WHERE t.is_system AND f.origin <> 'builtin'", Integer.class));
    }
}
