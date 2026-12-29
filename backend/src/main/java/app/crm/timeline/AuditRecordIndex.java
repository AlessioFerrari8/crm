package app.crm.timeline;

import app.crm.config.migration.DataMigration;
import app.crm.config.migration.Phase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// le ultime modifiche di un record si leggono senza scorrere tutto il registro (vedi ChangeSource)
@Component
public class AuditRecordIndex implements DataMigration {

    @Override
    public String key() {
        return "audit-log-record-index";
    }

    @Override
    public Phase phase() {
        return Phase.AFTER_SEED;
    }

    @Override
    public int order() {
        return 210;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_audit_log_record ON audit_log (resource_id, created_at DESC, id DESC)");
    }
}
