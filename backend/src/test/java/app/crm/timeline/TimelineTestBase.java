package app.crm.timeline;

import app.crm.authz.AbstractAuthzTest;
import app.crm.entities.FileObject;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.RecordNote;
import app.crm.entities.Role;
import app.crm.entities.User;
import app.crm.repositories.FileObjectRepository;
import app.crm.repositories.RecordNoteRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

abstract class TimelineTestBase extends AbstractAuthzTest {

    protected static final List<String> TYPES = List.of("company", "contact", "lead", "opportunity", "quote", "sales_order", "invoice",
            "ticket", "contract", "delivery_note", "visit_report", "communication", "task", "reminder", "calendar_event", "project");
    protected static final Instant NOON = Instant.parse("2026-03-02T12:00:00Z");

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected TransactionTemplate tx;
    @Autowired protected ActivityService activityService;
    @Autowired protected RecordNoteRepository notes;
    @Autowired protected FileObjectRepository files;

    // tutto con quello scope, tranne i tipi esclusi
    protected Role everything(PermScope scope, String... except) {
        return role(Stream.concat(Stream.of("activity", "time"), TYPES.stream()).filter(t -> !Arrays.asList(except).contains(t))
                .map(t -> rw(t, scope)).toArray(Perm[]::new));
    }

    protected Record company(User owner, String name) {
        return record("company", owner, "name", name);
    }

    protected Record contact(User owner, String name, Record company) {
        return company == null ? record("contact", owner, "name", name, "firstName", name)
                : record("contact", owner, "name", name, "firstName", name, "company", company.getId().toString());
    }

    protected Activity call(User author, Instant at, String text, Record... about) {
        return tx.execute(s -> activityService.record(new NewActivity("call", "out", "phone", text, null, null, at, null, "answered",
                "done", "manual", author.getId(), author.getName(), null, Arrays.stream(about).map(Record::getId).toList())));
    }

    protected RecordNote note(User author, Instant at, String text, Record about) {
        RecordNote note = new RecordNote();
        note.setRecordId(about.getId());
        note.setAuthorId(author.getId());
        note.setAuthorName(author.getName());
        note.setBody(text);
        note = notes.save(note);
        jdbc.update("update record_note set created_at = ? where id = ?", Timestamp.from(at), note.getId());
        return note;
    }

    protected FileObject file(User author, Instant at, String name, Record about) {
        FileObject file = new FileObject();
        file.setRecordId(about.getId());
        file.setUploadedBy(author.getId());
        file.setFilename(name);
        file.setMime("text/plain");
        file.setPath(name);
        file = files.save(file);
        jdbc.update("update file_object set created_at = ? where id = ?", Timestamp.from(at), file.getId());
        return file;
    }
}
