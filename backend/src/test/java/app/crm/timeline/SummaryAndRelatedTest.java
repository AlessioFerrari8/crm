package app.crm.timeline;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SummaryAndRelatedTest extends TimelineTestBase {

    @Autowired private SummaryService summaries;
    @Autowired private RelatedService related;

    private TimelineSummary summary(User who, Record opened) {
        return summaries.summary(actor(who), opened.getId());
    }

    private RelatedPanel panel(User who, Record opened, String type, String field) {
        return related.panels(actor(who), opened.getId()).stream()
                .filter(p -> p.objectKey().equals(type) && p.field().equals(field)).findFirst().orElse(null);
    }

    @Test
    void lastContactIsTheNewestCallOrIncomingTicket() {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        Record contact = contact(anna, "Mario", company);
        assertNull(summary(anna, company).lastContact());

        call(anna, NOON, "chiamata", contact);
        note(anna, NOON.plusSeconds(60), "una nota non è un contatto", company);
        assertEquals(new TimelineSummary.LastContact(NOON, "call", "out", anna.getName()), summary(anna, company).lastContact());

        record("ticket", anna, "subject", "interno", "contact", contact.getId().toString(), "receivedAt", "2026-04-01T10:00:00Z");
        record("ticket", anna, "subject", "da lui", "contact", contact.getId().toString(), "receivedAt", "2026-03-05T10:00:00Z", "fromEmail", "m@b.it");
        TimelineSummary.LastContact last = summary(anna, company).lastContact();
        assertEquals("ticket", last.kind());
        assertEquals("in", last.direction());
        // senza ticket resta la chiamata, senza attività resta il ticket
        assertEquals("call", summary(user(everything(PermScope.ALL, "ticket")), company).lastContact().kind());
        assertNull(summary(user(everything(PermScope.ALL, "ticket", "activity")), company).lastContact());
    }

    @Test
    void anActivityDeletedOrNotSentIsNotAContact() {
        User anna = user(everything(PermScope.ALL));
        Record contact = contact(anna, "Mario", null);
        Activity call = call(anna, NOON, "chiamata", contact);
        jdbc.update("update activity set status = 'failed' where id = ?", call.getId());
        assertNull(summary(anna, contact).lastContact());
        jdbc.update("update activity set status = 'sent' where id = ?", call.getId());
        assertEquals(NOON, summary(anna, contact).lastContact().at());
        jdbc.update("update activity set is_deleted = true where id = ?", call.getId());
        assertNull(summary(anna, contact).lastContact());
    }

    @Test
    void nextStepIsTheNearestThingStillToDo() {
        User anna = user(everything(PermScope.ALL));
        Record contact = contact(anna, "Mario", null);
        String id = contact.getId().toString();
        assertNull(summary(anna, contact).nextStep());
        Record undated = record("task", anna, "name", "Senza data", "status", "todo", "contact", id);
        assertEquals(new TimelineSummary.NextStep(null, "task", "Senza data", undated.getId()), summary(anna, contact).nextStep());

        String soon = Instant.now().plus(Duration.ofDays(3)).toString();
        Record event = record("calendar_event", anna, "name", "Sopralluogo", "start", soon, "contact", id);
        record("calendar_event", anna, "name", "Passato", "start", "2026-01-01T10:00:00Z", "contact", id);
        assertEquals(new TimelineSummary.NextStep(soon, "event", "Sopralluogo", event.getId()), summary(anna, contact).nextStep());

        String tomorrow = Instant.now().plus(Duration.ofDays(1)).toString();
        record("reminder", anna, "name", "Fatto", "dueAt", tomorrow, "done", true, "contact", id);
        record("reminder", anna, "name", "Doppione", "dueAt", tomorrow, "sourceObject", "task", "contact", id);
        record("reminder", anna, "name", "Sentirlo", "dueAt", tomorrow, "contact", id);
        assertEquals("Sentirlo", summary(anna, contact).nextStep().title());

        // già scaduta, ma è ancora da fare
        record("task", anna, "name", "Preventivo", "status", "todo", "dueDate", "2026-02-01", "contact", id);
        record("task", anna, "name", "Chiusa", "status", "done", "dueDate", "2026-01-01", "contact", id);
        assertEquals("2026-02-01", summary(anna, contact).nextStep().at());
        assertEquals("Sentirlo", summary(user(everything(PermScope.ALL, "task")), contact).nextStep().title());
    }

    // una richiesta non è ancora un cliente: chi richiama deve sapere di chi si parla, e la sua scheda che cosa viene dopo
    @Test
    void theStepPlannedWithACallBelongsToItsRecord() {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        for (Record about : List.of(record("lead", anna, "name", "Dal sito"), record("opportunity", anna, "name", "Tetto", "company", company.getId().toString()),
                record("ticket", anna, "subject", "Non va"), record("project", anna, "name", "Capannone"), contact(anna, "Mario", null))) {
            ActivityView call = activityService.create(actor(anna), new ActivityDto("call", null, null, null, null, null, null, "call_back",
                    List.of(about.getId()), null, new ActivityDto.NextTask("Richiamare " + about.getTitle(), "2031-01-02T09:00:00Z")), null);
            assertEquals(new TimelineSummary.NextStep("2031-01-02T09:00:00Z", "task", "Richiamare " + about.getTitle(), call.nextTaskId()),
                    summary(anna, about).nextStep());
        }
        // la trattativa è del cliente, e il passo compare anche da lui
        assertEquals("Richiamare Tetto", summary(anna, company).nextStep().title());
    }

    @Test
    void withOwnScopeOnlyTheirOwnCounts() {
        User anna = user(everything(PermScope.OWN));
        User boss = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        String id = company.getId().toString();
        Record others = contact(boss, "Lucia", company);
        call(boss, NOON, "di altri", others);
        record("task", boss, "name", "Di altri", "status", "todo", "company", id);
        record("quote", boss, "number", "1", "company", id);
        record("quote", anna, "number", "2", "company", id);

        assertEquals(new TimelineSummary(null, null), summary(anna, company));
        assertEquals(1, panel(anna, company, "quote", "company").count());
        assertEquals("2", panel(anna, company, "quote", "company").rows().getFirst().values().get("number"));
        assertEquals(0, panel(anna, company, "contact", "company").count());
        assertEquals(2, panel(boss, company, "quote", "company").count());
        assertNull(panel(user(everything(PermScope.ALL, "quote")), company, "quote", "company"));
    }

    @Test
    void panelsShowFiveRowsAndCountThemAll() {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        for (int i = 0; i < 6; i++) record("quote", anna, "number", "n" + i, "acceptToken", "segreto", "company", company.getId().toString());
        // relazione multipla
        record("quote", anna, "number", "lista", "company", List.of(company.getId().toString()));
        Record trashed = record("quote", anna, "number", "cestino", "company", company.getId().toString());
        trashed.setDeleted(true);
        records.save(trashed);
        record("quote", anna, "number", "altrui");

        RelatedPanel quotes = panel(anna, company, "quote", "company");
        assertEquals(7, quotes.count());
        assertEquals(5, quotes.rows().size());
        assertEquals("lista", quotes.rows().getFirst().values().get("number"));
        assertTrue(quotes.canCreate());
        assertTrue(quotes.columns().size() <= 4 && quotes.columns().stream().noneMatch(c -> c.key().equals("company") || c.key().equals("acceptToken")));
        // un riquadro vuoto c'è lo stesso: serve per "+ Nuovo"
        assertEquals(0, panel(anna, company, "invoice", "company").count());
        assertNull(panel(anna, company, "quote", "contact"));
    }

    @Test
    void theAddressesFollowTheRecord() throws Exception {
        User anna = user(everything(PermScope.OWN));
        Record mine = company(anna, "Rossi");
        Record others = company(user(), "Altri");
        User noPermission = user(role(rw("lead", PermScope.ALL)));
        mvc.perform(get("/api/records/{id}/summary", mine.getId()).with(as(anna))).andExpect(status().isOk())
                .andExpect(jsonPath("$.lastContact").isEmpty()).andExpect(jsonPath("$.nextStep").isEmpty());
        mvc.perform(get("/api/records/{id}/related", mine.getId()).with(as(anna))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.objectKey=='quote' && @.field=='company')].count").value(0));
        for (String address : List.of("summary", "related")) {
            mvc.perform(get("/api/records/{id}/" + address, others.getId()).with(as(anna))).andExpect(status().isNotFound());
            mvc.perform(get("/api/records/{id}/" + address, mine.getId()).with(as(noPermission))).andExpect(status().isForbidden());
        }
    }
}
