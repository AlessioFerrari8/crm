package app.crm.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// le tre automazioni a orario di serie. "in_days" è vero per tutti i giorni dell'intervallo e lo scheduler gira ogni ora:
// un contratto in scadenza creava un promemoria all'ora, quindi i due rinnovi si spengono. "Diverso da pagata" prendeva
// anche le bozze: scade solo una fattura inviata. Si tocca solo ciò che è ancora come era nato
@Component
public class QuietScheduledWorkflows implements DataMigration {

    static final String UNCHANGED = """
             WHERE seed_key = ? AND coalesce(graph -> 'nodes', '[]') = '[]'
               AND trigger = ?::jsonb AND conditions = ?::jsonb AND actions = ?::jsonb
            """;

    // come erano nati: chiave, trigger, condizioni, azioni
    static final Object[] CONTRACT_EXPIRING = {
            "contract-expiring",
            """
            {"type": "schedule", "cron": "0 7 * * *", "objectKey": "contract"}""",
            """
            {"all": [{"op": "in_days", "field": "endDate", "value": 30}]}""",
            """
            [{"type": "create_reminder", "title": "Rinnovo contratto {{record.title}}", "dueField": "endDate",
              "offsetDays": 7, "_objectKey": "contract"}]"""};

    static final Object[] SUBSCRIPTION_RENEWAL = {
            "subscription-renewal",
            """
            {"type": "schedule", "cron": "0 7 * * *", "objectKey": "subscription"}""",
            """
            {"all": [{"op": "in_days", "field": "renewalDate", "value": 7}]}""",
            """
            [{"type": "create_reminder", "title": "Rinnovo {{record.name}}", "dueField": "renewalDate",
              "_objectKey": "subscription"}]"""};

    @Override
    public String key() {
        return "quiet-scheduled-workflows";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 65;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.update("UPDATE workflow SET is_active = false" + UNCHANGED, CONTRACT_EXPIRING);
        jdbc.update("UPDATE workflow SET is_active = false" + UNCHANGED, SUBSCRIPTION_RENEWAL);
        jdbc.update("""
                UPDATE workflow SET conditions = '{"all": [{"op": "eq", "field": "status", "value": "sent"},
                                                           {"op": "lt", "field": "dueDate", "value": "today"}]}',
                    description = CASE WHEN description = 'Ogni mattina marca come scadute le fatture non pagate oltre la data e avvisa.'
                                       THEN 'Ogni mattina marca come scadute le fatture inviate e non pagate oltre la data e avvisa.'
                                       ELSE description END
                """ + UNCHANGED, "invoice-overdue",
                """
                {"type": "schedule", "cron": "0 6 * * *", "objectKey": "invoice"}""",
                """
                {"all": [{"op": "neq", "field": "status", "value": "paid"}, {"op": "lt", "field": "dueDate", "value": "today"}]}""",
                """
                [{"type": "update_record", "set": {"status": "overdue"}},
                 {"type": "notify_user", "target": "owner", "title": "Fattura scaduta: {{record.number}}"}]""");
    }
}
