package it.northleap.backend.authz;

import java.time.Instant;
import it.northleap.backend.entities.FileObject;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.TimeEntry;
import it.northleap.backend.entities.User;
import it.northleap.backend.portal.PortalUser;
import it.northleap.backend.portal.PortalUserRepository;
import it.northleap.backend.repositories.FileObjectRepository;
import it.northleap.backend.repositories.TimeEntryRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.services.MergeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Audit 21: unire due record li modifica e ne butta uno, quindi serve poter scrivere su entrambi. */
class MergeAccessTest extends AbstractAuthzTest {

    @Autowired private MergeService mergeService;
    @Autowired private FileObjectRepository files;
    @Autowired private TimeEntryRepository timeEntries;
    @Autowired private PortalUserRepository portalUsers;

    private MockHttpServletResponse merge(User who, Record winner, Record loser, String fields) throws Exception {
        return mvc.perform(post("/api/records/{w}/merge/{l}", winner.getId(), loser.getId()).with(as(who))
                .contentType(MediaType.APPLICATION_JSON).content("{\"fieldsFromLoser\":%s}".formatted(fields))).andReturn().getResponse();
    }

    @Test
    void youCanOnlyMergeYourOwnRecords() throws Exception {
        User me = user(role(rw("contact", PermScope.OWN)));
        Record mine = record("contact", me, "firstName", "Mia", "type", "private");
        Record second = record("contact", me, "firstName", "Mia 2", "type", "private");
        Record theirs = record("contact", user(), "firstName", "Altrui", "type", "private", "phone", "045 1");

        assertEquals(403, merge(me, mine, theirs, "[\"phone\"]").getStatus());
        assertEquals(403, merge(me, theirs, mine, "[]").getStatus());
        assertFalse(reload(theirs).isDeleted());
        assertFalse(reload(mine).isDeleted());
        assertEquals(200, merge(me, mine, second, "[]").getStatus());
        assertTrue(reload(second).isDeleted());
    }

    @Test
    void anAcceptedQuoteIsNeitherChangedNorThrownAway() throws Exception {
        User seller = user(role(rw("quote", PermScope.ALL)));
        Record accepted = record("quote", seller, "number", "P1", "status", "accepted", "acceptedAt", "2026-01-01T10:00:00Z");
        Record draft = record("quote", seller, "number", "P2", "status", "draft");

        assertEquals(400, merge(seller, accepted, draft, "[]").getStatus());
        assertEquals(400, merge(seller, draft, accepted, "[]").getStatus());
        assertFalse(reload(accepted).isDeleted());
    }

    @Test
    void onlyDeclaredFieldsMoveAndAMissingListIsFine() throws Exception {
        User me = user(role(rw("contact", PermScope.ALL)));
        Record winner = record("contact", me, "firstName", "Ada", "type", "private");
        Record loser = record("contact", me, "firstName", "Ada L.", "type", "private", "phone", "045 1", "campoCheNonEsiste", "x");

        assertEquals(200, merge(me, winner, loser, "[\"phone\",\"campoCheNonEsiste\"]").getStatus());
        assertEquals("045 1", reload(winner).getData().get("phone"));
        assertFalse(reload(winner).getData().containsKey("campoCheNonEsiste"));

        Record another = record("contact", me, "firstName", "Ada B.", "type", "private");
        assertEquals(200, merge(me, winner, another, "null").getStatus());
    }

    // restavano sul record nel cestino: invisibili, e cancellati per sempre svuotandolo
    @Test
    void filesHoursAndThePortalAccessFollowTheWinner() throws Exception {
        User me = user(role(rw("contact", PermScope.ALL)));
        Record winner = record("contact", me, "firstName", "Ada", "type", "private");
        Record loser = record("contact", me, "firstName", "Ada L.", "type", "private");
        FileObject file = new FileObject();
        file.setFilename("contratto.pdf");
        file.setMime("application/pdf");
        file.setPath(UUID.randomUUID() + ".pdf");
        file.setRecordId(loser.getId());
        files.save(file);
        TimeEntry hours = new TimeEntry();
        hours.setUserId(me.getId());
        hours.setRecordId(loser.getId());
        hours.setObjectKey("contact");
        hours.setStartedAt(Instant.now());
        hours.setEndedAt(Instant.now());
        timeEntries.save(hours);
        PortalUser customer = new PortalUser();
        customer.setEmail(UUID.randomUUID() + "@cliente.com");
        customer.setContactRecordId(loser.getId());
        portalUsers.save(customer);

        assertEquals(200, merge(me, winner, loser, "[]").getStatus());

        assertEquals(winner.getId(), files.findById(file.getId()).orElseThrow().getRecordId());
        assertEquals(winner.getId(), timeEntries.findById(hours.getId()).orElseThrow().getRecordId());
        assertEquals(winner.getId(), portalUsers.findById(customer.getId()).orElseThrow().getContactRecordId());
    }

    // A dentro B e B dentro A nello stesso istante: senza lock finivano entrambi nel cestino
    @Test
    void twoOppositeMergesLeaveOneRecord() throws Exception {
        User me = user(role(rw("contact", PermScope.ALL)));
        Actor actor = actor(me);
        for (int round = 0; round < 5; round++) {
            Record a = record("contact", me, "firstName", "A", "type", "private");
            Record b = record("contact", me, "firstName", "B", "type", "private");
            CyclicBarrier start = new CyclicBarrier(2);
            Callable<Boolean> aWins = () -> tryMerge(start, actor, a, b);
            Callable<Boolean> bWins = () -> tryMerge(start, actor, b, a);
            int done = 0;
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                for (Future<Boolean> f : List.of(pool.submit(aWins), pool.submit(bWins))) if (f.get()) done++;
            }
            assertEquals(1, done);
            assertNotEquals(reload(a).isDeleted(), reload(b).isDeleted());
        }
    }

    private boolean tryMerge(CyclicBarrier start, Actor actor, Record winner, Record loser) throws Exception {
        start.await();
        try {
            mergeService.merge(actor, winner.getId(), loser.getId(), List.of());
            return true;
        } catch (it.northleap.backend.exceptions.NotFoundException e) {
            return false;
        }
    }
}
