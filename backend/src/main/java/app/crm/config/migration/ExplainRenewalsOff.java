package app.crm.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// un rinnovo rinominato resta spento: ResumeRenewalWorkflows riaccende solo quelli che nessuno ha salvato. Non si sa se
// l'abbia spento anche il proprietario, quindi non si riaccende: si dice sulla pagina delle automazioni che si può
@Component
public class ExplainRenewalsOff implements DataMigration {

    @Override
    public String key() {
        return "explain-renewals-off";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 75;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        String explain = """
                UPDATE workflow SET off_code = 'WORKFLOW_RENEWAL_OFF'""" + QuietScheduledWorkflows.UNCHANGED + """
                   AND NOT is_active AND created_at < (SELECT applied_at FROM data_migration WHERE key = 'quiet-scheduled-workflows')
                """;
        jdbc.update(explain, QuietScheduledWorkflows.CONTRACT_EXPIRING);
        jdbc.update(explain, QuietScheduledWorkflows.SUBSCRIPTION_RENEWAL);
    }
}
