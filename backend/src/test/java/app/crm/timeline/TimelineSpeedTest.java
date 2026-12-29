package app.crm.timeline;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.security.Actor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// un cliente seguito per anni: 100.000 righe di registro sue e altre 100.000 dei suoi 1000 preventivi
class TimelineSpeedTest extends TimelineTestBase {

    private static final int LIMIT_MS = 300;

    @Autowired private TimelineService timeline;
    @Autowired private SummaryService summaries;
    @Autowired private RelatedService related;

    @Test
    void theFirstPageOfALongHistoryIsQuick() {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        String id = company.getId().toString();
        try {
            jdbc.update("""
                    insert into record (id, object_type_id, title, status, owner_id, data, is_deleted, created_at, updated_at)
                    select gen_random_uuid(), t.id, 'speed-' || n, 'sent', ?, jsonb_build_object('number', n::text, 'company', ?::text), false,
                           now() - n * interval '1 day', now()
                    from object_type t, generate_series(1, 1000) n where t.key = 'quote'
                    """, anna.getId(), id);
            String insert = """
                    insert into audit_log (id, actor_id, actor_type, action, resource, resource_id, created_at, diff)
                    select gen_random_uuid(), ?, 'user', 'update', '%s', %s, now() - n * interval '7 minutes',
                           jsonb_build_object('before', jsonb_build_object('email', n::text, 'notes', repeat('a', 500)),
                                              'after', jsonb_build_object('email', (n - 1)::text, 'notes', repeat('b', 500)))
                    from %s generate_series(1, %d) n %s
                    """;
            jdbc.update(insert.formatted("company", "'" + id + "'", "", 100_000, ""), anna.getId());
            jdbc.update(insert.formatted("quote", "r.id::text", "record r,", 100, "where r.title like 'speed-%'"), anna.getId());
            jdbc.execute("analyze audit_log");
            jdbc.execute("analyze record");

            Actor me = actor(anna);
            quick(30, "senza modifiche", () -> timeline.page(me, company.getId(), null, 30, List.of(), true).items());
            quick(30, "modifiche sue", () -> timeline.page(me, company.getId(), null, 30, List.of("change"), false).items());
            quick(30, "modifiche di tutti", () -> timeline.page(me, company.getId(), null, 30, List.of("change"), true).items());
            String next = timeline.page(me, company.getId(), null, 100, List.of("change"), true).nextCursor();
            quick(30, "modifiche di tutti, più in là", () -> timeline.page(me, company.getId(), next, 30, List.of("change"), true).items());
            quick(5, "riquadri", () -> related.panels(me, company.getId()).stream()
                    .filter(p -> p.objectKey().equals("quote") && p.count() == 1000).findFirst().orElseThrow().rows());
            quick(1, "riassunto", () -> List.of(summaries.summary(me, company.getId())));
        } finally {
            jdbc.update("delete from audit_log where actor_id = ?", anna.getId());
            jdbc.update("delete from record where title like 'speed-%'");
        }
    }

    // il migliore di cinque: il primo giro scalda la macchina, e il computer dei test fa anche altro
    private static void quick(int size, String what, Supplier<List<?>> answer) {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            long start = System.nanoTime();
            assertEquals(size, answer.get().size());
            best = Math.min(best, (System.nanoTime() - start) / 1_000_000);
        }
        System.out.println("TIMELINE " + what + ": " + best + " ms");
        assertTrue(best < LIMIT_MS, what + ": " + best + " ms");
    }
}
