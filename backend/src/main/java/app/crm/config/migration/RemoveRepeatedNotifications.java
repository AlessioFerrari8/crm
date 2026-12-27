package app.crm.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// le automazioni a orario giravano ogni ora e ripetevano la stessa notifica. Le notifiche le scrivono solo le automazioni,
// quindi non serve distinguerle: di quelle uguali per utente, testo e link resta la più recente. Tutto nel
// database, a blocchi
@Component
public class RemoveRepeatedNotifications implements DataMigration {

    private static final int BATCH = 20_000;

    @Override
    public String key() {
        return "remove-repeated-notifications";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 120;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        int removed;
        do {
            removed = jdbc.update("""
                    DELETE FROM notification WHERE id IN (
                        SELECT id FROM (SELECT id, row_number() OVER (PARTITION BY user_id, title, body, link
                                                                      ORDER BY created_at DESC, id DESC) AS position
                                        FROM notification) n
                        WHERE position > 1 LIMIT ?)
                    """, BATCH);
        } while (removed == BATCH);
    }
}
