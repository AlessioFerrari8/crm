package app.crm.timeline;

import app.crm.entities.FileObject;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.services.FileStorageService;
import app.crm.services.MergeService;
import app.crm.services.RecordPurgeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnedActivitiesTest extends TimelineTestBase {

    @Autowired private MergeService merge;
    @Autowired private RecordPurgeService purge;
    @Autowired private FileStorageService storage;
    @Autowired private ActivityRepository activities;
    @Autowired private ActivityLinkRepository links;

    private User owner;

    @BeforeEach
    void someone() {
        owner = user(systemRole("owner"));
    }

    private Path attach(Activity activity) {
        FileObject file = storage.store(new MockMultipartFile("file", "a.txt", "text/plain", "x".getBytes()), owner.getId(), null);
        file.setActivityId(activity.getId());
        return storage.resolveOnDisk(files.save(file));
    }

    private void purge(Record record) {
        record.setDeleted(true);
        records.save(record);
        purge.purge(actor(owner), record.getObjectType().getKey(), record.getId(), null);
    }

    private Activity outcome(Record event) {
        return tx.execute(s -> activityService.record(new NewActivity("meeting", null, "in_person", "esito", null, null, NOON, null, "done",
                "done", "manual", owner.getId(), "x", event.getId(), List.of(event.getId()))));
    }

    @Test
    void mergingMovesActivitiesWithoutDoubleLinks() {
        Record winner = contact(owner, "Ada", null);
        Record loser = contact(owner, "Ada L.", null);
        Activity both = call(owner, NOON, "tutti e due", loser, winner);
        Activity one = call(owner, NOON, "solo il doppione", loser);

        merge.merge(actor(owner), winner.getId(), loser.getId(), List.of());

        for (Activity activity : List.of(both, one)) {
            List<ActivityLink> left = links.findByActivityId(activity.getId());
            assertEquals(1, left.size());
            assertEquals(winner.getId(), left.getFirst().getRecordId());
            assertEquals(ActivityLink.MAIN, left.getFirst().getRole());
        }
    }

    @Test
    void mergedMeetingsKeepOneOutcomeOnTheEvent() {
        Record winner = record("calendar_event", owner, "name", "A", "title", "A", "start", "2026-01-01T10:00:00Z");
        Record second = record("calendar_event", owner, "name", "B", "title", "B", "start", "2026-01-01T10:00:00Z");
        Record third = record("calendar_event", owner, "name", "C", "title", "C", "start", "2026-01-01T10:00:00Z");
        Activity moved = outcome(second);
        merge.merge(actor(owner), winner.getId(), second.getId(), List.of());
        assertEquals(winner.getId(), activities.findById(moved.getId()).orElseThrow().getEventId());

        Activity extra = outcome(third);
        merge.merge(actor(owner), winner.getId(), third.getId(), List.of());
        assertNull(activities.findById(extra.getId()).orElseThrow().getEventId());
        assertEquals(winner.getId(), links.findByActivityId(extra.getId()).getFirst().getRecordId());
    }

    @Test
    void purgingTakesOnlyActivitiesLeftWithoutRecords() {
        Record contact = contact(owner, "Ada", null);
        Record other = contact(owner, "Ugo", null);
        Activity alone = call(owner, NOON, "privata", contact);
        Activity shared = call(owner, NOON, "in due", contact, other);
        Path gone = attach(alone);
        Path kept = attach(shared);

        purge(contact);
        assertTrue(activities.findById(alone.getId()).isEmpty());
        assertTrue(files.findByActivityIdOrderByCreatedAt(alone.getId()).isEmpty());
        assertFalse(Files.exists(gone));
        assertTrue(Files.exists(kept));
        assertEquals(other.getId(), links.findByActivityId(shared.getId()).getFirst().getRecordId());

        purge(other);
        assertTrue(activities.findById(shared.getId()).isEmpty());
        assertFalse(Files.exists(kept));
    }
}
