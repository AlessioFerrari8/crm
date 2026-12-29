package app.crm.timeline;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.RecordNote;
import app.crm.entities.User;
import app.crm.security.Actor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TimelineTest extends TimelineTestBase {

    @Autowired private TimelineService timeline;
    @Autowired private RecordRelations relations;

    private List<String> texts(User who, Record opened, String... kinds) {
        return timeline.page(actor(who), opened.getId(), null, 100, List.of(kinds), true).items().stream()
                .map(i -> i.title() != null ? i.title() : i.text()).toList();
    }

    // tutte le sorgenti allo stesso istante: l'ordine lo fanno gli id, e deve essere lo stesso nel database e in Java
    @Test
    void pagesNeverLoseOrRepeatAnItemEvenAtTheSameInstant() {
        User anna = user(everything(PermScope.ALL));
        Record contact = contact(anna, "Mario", null);
        for (int i = 0; i < 9; i++) {
            call(anna, NOON, "chiamata", contact);
            note(anna, NOON, "nota", contact);
            file(anna, NOON, "file", contact);
        }
        note(anna, NOON.plusSeconds(1), "dopo", contact);
        note(anna, NOON.minusSeconds(1), "prima", contact);

        Actor me = actor(anna);
        List<UUID> all = timeline.page(me, contact.getId(), null, 100, List.of(), true).items().stream().map(TimelineItem::id).toList();
        assertEquals(29, all.size());
        for (int size : new int[]{1, 4, 7, 28, 29}) {
            List<UUID> walked = new ArrayList<>();
            String cursor = null;
            do {
                TimelinePage page = timeline.page(me, contact.getId(), cursor, size, List.of(), true);
                assertTrue(page.items().size() <= size);
                page.items().forEach(i -> walked.add(i.id()));
                cursor = page.nextCursor();
            } while (cursor != null);
            assertEquals(all, walked, "pages of " + size);
        }
        assertEquals(29, Set.copyOf(all).size());
    }

    @Test
    void theCompanyShowsItsContactsAndNotTheOtherWayRound() {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        Record contact = contact(anna, "Mario", company);
        Record quote = record("quote", anna, "number", "2026-14", "contact", List.of(contact.getId().toString()));
        call(anna, NOON, "con Mario", contact);
        call(anna, NOON.plusSeconds(1), "con tutti", contact, company);
        note(anna, NOON.plusSeconds(2), "sul preventivo", quote);
        note(anna, NOON.plusSeconds(3), "sull'azienda", company);
        call(anna, NOON, "altri", contact(anna, "Estraneo", null));

        assertEquals(List.of("sull'azienda", "sul preventivo", "con tutti", "con Mario"), texts(anna, company, "call", "note"));
        assertEquals(List.of("sul preventivo", "con tutti", "con Mario"), texts(anna, contact, "call", "note"));

        List<TimelineItem> items = timeline.page(actor(anna), company.getId(), null, 10, List.of("call", "note"), true).items();
        assertEquals(new TimelineItem.Origin(quote.getId(), "quote", quote.getTitle()), items.get(1).origin());
        // collegata anche all'azienda: è sua, non "da Mario"
        assertNull(items.get(2).origin());
        assertEquals("Mario", items.get(3).origin().title());
        assertEquals(1, timeline.page(actor(anna), company.getId(), null, 10, List.of("note"), false).items().size());
    }

    @Test
    void onlyWhatCanBeReadIsThere() {
        User boss = user(everything(PermScope.ALL));
        User anna = user(everything(PermScope.OWN));
        Record company = company(anna, "Rossi");
        Record mine = contact(anna, "Mario", company);
        Record others = contact(boss, "Lucia", company);
        Record invoice = record("invoice", anna, "number", "7", "company", company.getId().toString());
        Record trashed = record("quote", anna, "number", "8", "company", company.getId().toString());
        note(boss, NOON, "mia", mine);
        note(boss, NOON.plusSeconds(1), "di altri", others);
        note(boss, NOON.plusSeconds(2), "fattura", invoice);
        note(boss, NOON.plusSeconds(3), "cestino", trashed);
        call(boss, NOON.plusSeconds(4), "chiamata di altri", others);
        file(boss, NOON.plusSeconds(5), "file di altri", others);
        trashed.setDeleted(true);
        records.save(trashed);

        assertEquals(List.of("fattura", "mia"), texts(anna, company, "note", "call", "file"));
        assertEquals(List.of("file di altri", "chiamata di altri", "fattura", "di altri", "mia"), texts(boss, company, "note", "call", "file"));
        assertEquals(List.of("mia"), texts(anna, mine, "note", "call", "file"));
        User withoutInvoices = user(everything(PermScope.ALL, "invoice"));
        assertEquals(List.of("di altri", "mia"), texts(withoutInvoices, company, "note"));
        User withoutActivities = user(everything(PermScope.ALL, "activity"));
        assertEquals(List.of(), texts(withoutActivities, company, "call"));
        assertEquals(Set.of(mine.getId(), invoice.getId()), Set.copyOf(relations.relatedIds(actor(anna), company)));
    }

    @Test
    void theAddressAnswersOnlyForReadableRecordsAndKnownValues() throws Exception {
        User anna = user(everything(PermScope.OWN));
        Record mine = company(anna, "Rossi");
        note(anna, NOON, "nota", mine);
        String url = "/api/records/{id}/timeline";
        mvc.perform(get(url, mine.getId()).param("limit", "1").with(as(anna))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].kind").value("note")).andExpect(jsonPath("$.items[0].at").value("2026-03-02T12:00:00Z"))
                .andExpect(jsonPath("$.items[0].data.customerVisible").value(false)).andExpect(jsonPath("$.items[0].data.mine").value(true));
        mvc.perform(get(url, company(user(), "Altri").getId()).with(as(anna))).andExpect(status().isNotFound());
        mvc.perform(get(url, mine.getId()).with(as(user(role(rw("lead", PermScope.ALL)))))).andExpect(status().isForbidden());
        for (String cursor : new String[]{"%%%", "YQ", new TimelineCursor(java.time.Instant.MAX, UUID.randomUUID()).encode()}) {
            mvc.perform(get(url, mine.getId()).param("cursor", cursor).with(as(anna))).andExpect(status().isBadRequest());
        }
        mvc.perform(get(url, mine.getId()).param("kinds", "note,fax").with(as(anna))).andExpect(status().isBadRequest());
    }

    @Test
    void onlyTheAuthorCorrectsANote() throws Exception {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        RecordNote note = note(anna, NOON, "sbagliata", company);
        String url = "/api/records/{id}/notes/{note}";
        String change = "{\"body\":\"giusta\"}";
        mvc.perform(patch(url, company.getId(), note.getId()).with(as(user(everything(PermScope.ALL)))).contentType(MediaType.APPLICATION_JSON)
                .content(change)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NOTE_NOT_YOURS"));
        mvc.perform(patch(url, company(anna, "Bianchi").getId(), note.getId()).with(as(anna)).contentType(MediaType.APPLICATION_JSON)
                .content(change)).andExpect(status().isNotFound());
        mvc.perform(patch(url, company.getId(), note.getId()).with(as(anna)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"  \"}")).andExpect(status().isBadRequest());
        mvc.perform(patch(url, company.getId(), note.getId()).with(as(anna)).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isOk()).andExpect(jsonPath("$.body").value("giusta"))
                .andExpect(jsonPath("$.customerVisible").value(false)).andExpect(jsonPath("$.updatedAt").isNotEmpty());
    }
}
