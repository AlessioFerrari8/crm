package app.crm.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.stream.Stream;

// i due rinnovi spenti da QuietScheduledWorkflows si riaccendono: adesso il motore riconosce il promemoria che ha già creato.
// Solo se li aveva spenti lei: c'erano già quando è passata, e nessuno li ha mai salvati, né prima né dopo
@Component
public class ResumeRenewalWorkflows implements DataMigration {

    @Override
    public String key() {
        return "resume-renewal-workflows";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 70;
    }

    // i promemoria creati prima non dicono quale automazione li ha fatti: senza, il primo giro li rifarebbe tutti.
    // Le date senza ora erano lette in UTC, e quella del contratto è una settimana dopo il promemoria
    private static final String SIGN = """
            UPDATE record r SET data = r.data || jsonb_build_object('sourceWorkflow', w.id::text,
                    'sourceDue', (left(r.data ->> 'dueAt', 10)::date + ?)::text)
              FROM workflow w, object_type t
             WHERE w.seed_key = ? AND t.id = r.object_type_id AND t.key = 'reminder'
               AND r.data ->> 'sourceObject' = ? AND r.data ->> 'sourceId' IS NOT NULL AND r.data ->> 'sourceWorkflow' IS NULL
               AND r.data ->> 'title' LIKE 'Rinnovo %' AND r.data ->> 'dueAt' ~ '^\\d{4}-\\d{2}-\\d{2}T'
            """;

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.update(SIGN, 7, "contract-expiring", "contract");
        jdbc.update(SIGN, 0, "subscription-renewal", "subscription");
        // updated_at: riacceso aspetta il suo orario, invece di recuperare subito quello di ieri
        String resume = """
                UPDATE workflow SET is_active = true, updated_at = now()""" + QuietScheduledWorkflows.UNCHANGED + """
                   AND NOT is_active AND coalesce(updated_at, created_at) < created_at + interval '1 second'
                   AND created_at < (SELECT applied_at FROM data_migration WHERE key = 'quiet-scheduled-workflows')
                """;
        Stream.of(QuietScheduledWorkflows.CONTRACT_EXPIRING, QuietScheduledWorkflows.SUBSCRIPTION_RENEWAL)
                .forEach(born -> jdbc.update(resume, born));
    }
}
