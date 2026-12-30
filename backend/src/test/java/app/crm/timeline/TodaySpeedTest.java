package app.crm.timeline;

import app.crm.entities.PermScope;
import app.crm.entities.User;
import app.crm.security.Actor;
import app.crm.services.today.TodayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

// un'azienda con 5.000 clienti e 50.000 attività: 1.000 trattative aperte, 800 preventivi inviati, 1.000 attività da fare
class TodaySpeedTest extends TimelineTestBase {

    private static final int LIMIT_MS = 300;
    private static final int CUSTOMERS = 5000;

    @Autowired private TodayService today;

    @Test
    void theNewBlocksAreQuick() {
        User anna = user(everything(PermScope.ALL));
        try {
            // metà aziende e metà contatti, tre su cinque di un'azienda
            add(anna, "company", 2500, "jsonb_build_object('name', 'speed ' || n)", "null", 1);
            jdbc.execute("create table speed_customer as select row_number() over () as n, r.id, 'company' as key from record r where r.title like 'speed-company-%'");
            add(anna, "contact", 2500, "jsonb_build_object('firstName', 'speed ' || n) || case when n % 5 < 3 then jsonb_build_object('company', "
                    + "(select c.id from speed_customer c where c.n = n.n)) else '{}' end", "null", 1);
            jdbc.execute("insert into speed_customer select 2500 + row_number() over (), r.id, 'contact' from record r where r.title like 'speed-contact-%'");
            jdbc.execute("create unique index on speed_customer (n)");

            add(anna, "opportunity", 5000, CUSTOMER + " || jsonb_build_object('amount', n)", "case when n % 5 = 0 then 'proposal' else 'won' end", 7);
            add(anna, "quote", 4000, CUSTOMER + " || jsonb_build_object('number', n, 'total', n, 'sentAt', (now() - n * interval '3 hours'))",
                    "case when n % 5 = 0 then 'sent' else 'accepted' end", 11);
            add(anna, "task", 10_000, CUSTOMER + " || jsonb_build_object('dueDate', now() + (n - 9000) * interval '1 hour')", "case when n % 10 = 0 then 'todo' else 'done' end", 13);
            add(anna, "ticket", 3000, CUSTOMER + " || jsonb_build_object('fromEmail', 'a@b.it', 'receivedAt', now() - n * interval '9 hours')", "'closed'", 17);
            add(anna, "calendar_event", 5000, CUSTOMER + " || jsonb_build_object('start', now() - n * interval '3 hours')", "null", 19);
            jdbc.update("""
                    insert into activity (id, kind, channel, occurred_at, status, source, author_id, author_name, is_deleted, created_at, updated_at, subject)
                    select gen_random_uuid(), 'call', 'phone', now() - n * interval '30 minutes', 'done', 'manual', ?, 'Anna', false, now(), now(), 'speed ' || n
                    from generate_series(1, 50000) n
                    """, anna.getId());
            jdbc.update("""
                    insert into activity_link (id, activity_id, record_id, role)
                    select gen_random_uuid(), a.id, c.id, 'main' from activity a
                    join speed_customer c on c.n = 1 + (split_part(a.subject, ' ', 2)::int * 7919) % 5000 where a.subject like 'speed %'
                    """);
            for (String table : List.of("record", "activity", "activity_link")) jdbc.execute("vacuum analyze " + table);

            for (User who : List.of(anna, user(everything(PermScope.OWN)))) {
                Actor me = actor(who);
                for (String key : List.of("outcome", "recontact")) {
                    long best = Long.MAX_VALUE, rows = 0;
                    for (int i = 0; i < 5; i++) {
                        long start = System.nanoTime();
                        rows = today.list(key, me, today.now()).total();
                        best = Math.min(best, (System.nanoTime() - start) / 1_000_000);
                    }
                    System.out.println("TODAY " + key + ": " + best + " ms, " + rows);
                    assertTrue(best < LIMIT_MS, key + ": " + best + " ms");
                }
            }
        } finally {
            jdbc.execute("drop table if exists speed_customer");
            jdbc.update("delete from activity_link where activity_id in (select id from activity where subject like 'speed %')");
            jdbc.update("delete from activity where subject like 'speed %'");
            jdbc.update("delete from record where title like 'speed-%'");
        }
    }

    // il cliente dell'n-esimo record, sparso fra tutti
    private static final String CUSTOMER = "(select jsonb_build_object(c.key, c.id) from speed_customer c where c.n = 1 + (n.n * 31 * %d) % " + CUSTOMERS + ")";

    private void add(User owner, String type, int count, String data, String status, int spread) {
        jdbc.update("""
                insert into record (id, object_type_id, title, status, owner_id, data, is_deleted, created_at, updated_at)
                select gen_random_uuid(), t.id, 'speed-%s-' || n, %s, ?, %s, false, now() - n * interval '4 hours', now()
                from object_type t, generate_series(1, %d) n(n) where t.key = '%s'
                """.formatted(type, status, data.replace("%d", String.valueOf(spread)), count, type), owner.getId());
    }
}
