package app.crm.timeline;

import app.crm.config.migration.DataMigration;
import app.crm.config.migration.Phase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// un evento ha un solo esito. Quello cancellato non conta: se ne può scrivere un altro
@Component
public class OneOutcomePerEvent implements DataMigration {

    @Override
    public String key() {
        return "activity-one-per-event";
    }

    @Override
    public Phase phase() {
        return Phase.AFTER_SEED;
    }

    @Override
    public int order() {
        return 200;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_activity_event ON activity (event_id) "
                + "WHERE event_id IS NOT NULL AND NOT is_deleted");
    }
}
