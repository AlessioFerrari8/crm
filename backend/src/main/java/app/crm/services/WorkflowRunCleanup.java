package app.crm.services;

import app.crm.config.StartupGate;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;

// il registro delle esecuzioni crescerebbe per sempre. I doppioni dei promemoria si riconoscono dai record creati, non da qui.
// Una volta al giorno e poco dopo ogni avvio: un PC spento la notte non perde mai il suo turno
@Component
@RequiredArgsConstructor
public class WorkflowRunCleanup {

    static final int KEEP_DAYS = 90;
    static final int KEEP_EMPTY_PASSES = 100;
    static final int BLOCK = 5000;

    // in coda e in corso restano sempre
    private static final String OLD = """
            DELETE FROM workflow_run WHERE id IN (
                SELECT id FROM workflow_run WHERE status IN ('SUCCESS', 'FAILED') AND started_at < ? LIMIT ?)
            """;

    // solo i giri a orario finiti bene che non hanno trovato niente
    private static final String EMPTY_PASSES = """
            DELETE FROM workflow_run WHERE id IN (
                SELECT id FROM (
                    SELECT id, row_number() OVER (PARTITION BY workflow_id ORDER BY started_at DESC) AS position
                      FROM workflow_run WHERE status = 'SUCCESS' AND matched_records = 0) passes
                 WHERE position > ? LIMIT ?)
            """;

    private final JdbcTemplate jdbc;
    private final StartupGate startupGate;

    @Scheduled(initialDelay = 10, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
    public void handle() {
        if (startupGate.isReady()) clean(Instant.now());
    }

    // ogni blocco è una transazione sua: la tabella non resta bloccata a lungo
    void clean(Instant now) {
        Timestamp limit = Timestamp.from(now.minus(KEEP_DAYS, ChronoUnit.DAYS));
        while (jdbc.update(OLD, limit, BLOCK) == BLOCK) ;
        while (jdbc.update(EMPTY_PASSES, KEEP_EMPTY_PASSES, BLOCK) == BLOCK) ;
    }
}
