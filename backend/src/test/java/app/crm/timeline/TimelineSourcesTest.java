package app.crm.timeline;

import app.crm.dtos.HistoryEntry;
import app.crm.entities.AuditLog;
import app.crm.entities.EInvoice;
import app.crm.entities.EInvoiceStatus;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.TimeEntry;
import app.crm.entities.User;
import app.crm.modules.ModuleSwitchService;
import app.crm.repositories.AuditLogRepository;
import app.crm.repositories.EInvoiceRepository;
import app.crm.repositories.TimeEntryRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TimelineSourcesTest extends TimelineTestBase {

    @Autowired private TimelineService timeline;
    @Autowired private AuditLogRepository audit;
    @Autowired private TimeEntryRepository hours;
    @Autowired private EInvoiceRepository eInvoices;
    @Autowired private ModuleSwitchService switches;

    private List<TimelineItem> items(User who, Record opened, String... kinds) {
        return timeline.page(actor(who), opened.getId(), null, 100, List.of(kinds), true).items();
    }

    private AuditLog change(Record record, User author, Instant at, String action, Map<String, Object> before, Map<String, Object> after) {
        AuditLog log = new AuditLog();
        log.setAction(action);
        log.setActorId(author.getId());
        log.setResource(record.getObjectType().getKey());
        log.setResourceId(record.getId().toString());
        if (before != null) log.setDiff(Map.of("before", before, "after", after));
        log = audit.save(log);
        jdbc.update("update audit_log set created_at = ? where id = ?", Timestamp.from(at), log.getId());
        return log;
    }

    @Test
    void relatedDocumentsAndRequestsAreBornInTheStream() {
        User anna = user(everything(PermScope.ALL));
        Record contact = contact(anna, "Mario", null);
        String id = contact.getId().toString();
        Record quote = record("quote", anna, "number", "2026-14", "status", "sent", "total", 1220.5, "contact", id);
        Record ticket = record("ticket", anna, "subject", "Non va", "status", "open", "fromEmail", "a@b.it", "contact", id,
                "receivedAt", "2026-03-02T12:00:00Z", "description", "Aiuto");
        Record old = record("communication", anna, "subject", "Vecchia", "channel", "whatsapp", "date", "2025-01-10", "contact", id);
        record("quote", anna, "number", "altrui");

        List<TimelineItem> items = items(anna, contact);
        assertEquals(List.of(quote.getId(), ticket.getId(), old.getId()), items.stream().map(TimelineItem::id).toList());
        TimelineItem first = items.getFirst();
        assertEquals("quote", first.kind());
        assertEquals("sent", first.status());
        assertEquals(new BigDecimal("1220.50"), first.data().get("amount"));
        assertEquals("2026-14", first.data().get("number"));
        assertEquals(quote.getId(), first.origin().id());
        assertEquals("in", items.get(1).direction());
        assertEquals("Aiuto", items.get(1).text());
        assertEquals("whatsapp", items.get(2).channel());
        // un giorno senza ora è la mezzanotte dell'azienda
        assertEquals(Instant.parse("2025-01-09T23:00:00Z"), items.get(2).at());
        assertEquals(List.of(), items(user(everything(PermScope.ALL, "quote")), contact, "quote"));
    }

    @Test
    void aMeetingAndItsOutcomeAreOneItem() {
        User anna = user(everything(PermScope.ALL));
        Record contact = contact(anna, "Mario", null);
        String id = contact.getId().toString();
        Instant now = Instant.now();
        Record past = record("calendar_event", anna, "name", "Sopralluogo", "contact", id, "start", now.minus(Duration.ofHours(3)).toString(),
                "end", now.minus(Duration.ofHours(1)).toString(), "location", "Rovereto");
        record("calendar_event", anna, "name", "Collaudo", "contact", id, "start", now.plus(Duration.ofDays(1)).toString());
        // tutto il giorno, cominciato da poco: non è finito
        record("calendar_event", anna, "name", "Fiera", "contact", id, "start", now.minus(Duration.ofHours(4)).toString(), "allDay", true);

        List<TimelineItem> before = items(anna, contact);
        assertEquals(List.of("Collaudo planned", "Sopralluogo ended", "Fiera planned"), before.stream().map(i -> i.title() + " " + i.status()).toList());
        assertEquals(120, before.get(1).durationMin());
        assertEquals("Rovereto", before.get(1).data().get("location"));

        ActivityDto outcome = new ActivityDto("meeting", null, null, null, "Tutto bene", null, null, "done", null, past.getId(), null);
        ActivityView written = activityService.create(actor(anna), outcome, null);
        List<TimelineItem> after = items(anna, contact);
        assertEquals(3, after.size());
        TimelineItem meeting = after.stream().filter(i -> i.id().equals(written.id())).findFirst().orElseThrow();
        assertEquals("Sopralluogo", meeting.title());
        assertEquals(past.getId(), meeting.data().get("eventId"));
        // dalla scheda dell'evento si legge com'è andata
        assertEquals(written.id(), items(anna, past).getFirst().id());
        // chi non legge le attività continua a vedere l'evento
        assertEquals(3, items(user(everything(PermScope.ALL, "activity")), contact).size());

        activityService.delete(actor(anna), written.id());
        assertEquals("ended", items(anna, contact).stream().filter(i -> i.id().equals(past.getId())).findFirst().orElseThrow().status());
    }

    // una richiesta non è ancora un cliente, ma la riunione è la sua
    @Test
    void aMeetingPlannedFromARequestStaysWithIt() throws Exception {
        User anna = user(everything(PermScope.ALL));
        Record lead = record("lead", anna, "name", "Dal sito");
        String event = JsonPath.read(mvc.perform(post("/api/records/calendar_event").with(as(anna)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"data\":{\"title\":\"Sopralluogo\",\"start\":\"2026-03-02T12:00:00Z\",\"about\":\"" + lead.getId() + "\"}}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");
        assertEquals(List.of(event), items(anna, lead).stream().map(i -> i.id().toString()).toList());

        ActivityView written = activityService.create(actor(anna),
                new ActivityDto("meeting", null, null, null, null, null, null, "done", null, UUID.fromString(event), null), null);
        assertEquals(List.of(written.id()), items(anna, lead).stream().map(TimelineItem::id).toList());
        // tolto l'evento dal calendario, com'è andata resta scritto
        jdbc.update("update record set is_deleted = true where id = ?", UUID.fromString(event));
        assertEquals(List.of(written.id()), items(anna, lead).stream().map(TimelineItem::id).toList());
    }

    @Test
    void onlyFinishedTasksAreHistory() {
        User anna = user(everything(PermScope.ALL));
        Record contact = contact(anna, "Mario", null);
        String id = contact.getId().toString();
        record("task", anna, "name", "Da fare", "status", "todo", "contact", id);
        record("task", anna, "name", "Fatta", "status", "done", "completedAt", "2026-03-02T12:00:00Z", "contact", id);
        TimelineItem task = items(anna, contact).getFirst();
        assertEquals("Fatta", task.title());
        assertEquals(NOON, task.at());
        assertEquals(1, items(anna, contact).size());
    }

    @Test
    void hoursFollowTheirOwnPermission() {
        User anna = user(role(rw("ticket", PermScope.ALL), rw("time", PermScope.OWN)));
        User bruno = user(role(rw("ticket", PermScope.ALL), rw("time", PermScope.ALL)));
        Record ticket = record("ticket", anna, "subject", "Non va");
        for (User worker : List.of(anna, bruno)) {
            for (boolean running : new boolean[]{false, true}) {
                TimeEntry entry = new TimeEntry();
                entry.setUserId(worker.getId());
                entry.setRecordId(ticket.getId());
                entry.setObjectKey("ticket");
                entry.setStartedAt(NOON);
                entry.setEndedAt(running ? null : NOON.plusSeconds(1800));
                entry.setMinutes(30);
                hours.save(entry);
            }
        }
        assertEquals(1, items(anna, ticket).size());
        assertEquals(30, items(anna, ticket).getFirst().durationMin());
        assertEquals(2, items(bruno, ticket).size());
        assertEquals(0, items(user(role(rw("ticket", PermScope.ALL))), ticket).size());
        switches.set(actor(user(systemRole("owner"))), Map.of("projects", false), true, null);
        try {
            assertEquals(0, items(bruno, ticket).size());
        } finally {
            switches.set(actor(user(systemRole("owner"))), Map.of("projects", true), false, null);
        }
    }

    @Test
    void anElectronicInvoiceShowsItsStateAndLastReceipt() {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        Record invoice = record("invoice", anna, "number", "7", "company", company.getId().toString());
        EInvoice e = new EInvoice();
        e.setInvoice(invoice);
        e.setXml("<xml/>");
        e.setStatus(EInvoiceStatus.REJECTED);
        e.setFilename("IT" + UUID.randomUUID() + ".xml");
        e.setSentAt(NOON);
        e.setNotifications(List.of(Map.of("type", "RC", "message", "ok"), Map.of("type", "NS", "message", "Codice errato")));
        eInvoices.save(e);

        TimelineItem item = items(anna, company, "einvoice").getFirst();
        assertEquals("rejected", item.status());
        assertEquals("Codice errato", item.text());
        assertEquals(invoice.getId(), item.origin().id());
        assertEquals(List.of(), items(user(everything(PermScope.ALL, "invoice")), company, "einvoice"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void changesAreFoldedByPersonAndHour() {
        User anna = user(everything(PermScope.ALL));
        User bruno = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        change(company, anna, NOON, "create", null, null);
        change(company, anna, NOON.plusSeconds(60), "update", Map.of("email", "a@b.it", "city", "Ala"), Map.of("email", "b@b.it", "city", "Arco"));
        change(company, anna, NOON.plusSeconds(120), "update", Map.of("email", "b@b.it", "city", "Arco"), Map.of("email", "c@b.it", "city", "Ala"));
        change(company, bruno, NOON.plusSeconds(130), "update", Map.of("name", "Rosi"), Map.of("name", "Rossi"));
        AuditLog later = change(company, anna, NOON.plusSeconds(3600), "update", Map.of("email", "c@b.it"), Map.of("email", "d@b.it"));

        List<TimelineItem> all = items(anna, company, "change");
        assertEquals(4, all.size());
        assertEquals(later.getId(), all.getFirst().id());
        TimelineItem folded = all.get(2);
        assertEquals(NOON.plusSeconds(120), folded.at());
        assertEquals(2, folded.data().get("count"));
        // il comune è tornato com'era
        assertEquals(List.of(new HistoryEntry.Change("Email", "a@b.it", "c@b.it")), folded.data().get("changes"));
        assertEquals("Creato", all.get(3).title());
        assertNull(folded.origin());

        // una alla volta escono le stesse voci, anche se il cursore cade dentro un gruppo
        List<UUID> walked = new ArrayList<>();
        String cursor = null;
        do {
            TimelinePage page = timeline.page(actor(anna), company.getId(), cursor, 1, List.of("change"), true);
            page.items().forEach(i -> walked.add(i.id()));
            cursor = page.nextCursor();
        } while (cursor != null);
        assertEquals(all.stream().map(TimelineItem::id).toList(), walked);
        // senza chiederle non ci sono
        assertEquals(List.of(), items(anna, company));
    }

    // nessuna delle due ha campi da mostrare: le distingue l'azione
    @Test
    void anUpdatePutBackAsItWasIsToldFromACreation() {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        change(company, anna, NOON, "create", null, null);
        change(company, anna, NOON.plusSeconds(60), "update", Map.of("city", "Ala"), Map.of("city", "Arco"));
        change(company, anna, NOON.plusSeconds(120), "update", Map.of("city", "Arco"), Map.of("city", "Ala"));

        List<TimelineItem> items = items(anna, company, "change");
        assertEquals(List.of("update", "create"), items.stream().map(i -> i.data().get("action")).toList());
        items.forEach(i -> assertEquals(List.of(), i.data().get("changes")));
    }

    @Test
    void changesOfRelatedRecordsNeverShowTheAcceptanceLink() throws Exception {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        Record quote = record("quote", anna, "number", "2026-15", "company", company.getId().toString());
        Map<String, Object> before = new HashMap<>(Map.of("status", "draft"));
        before.put("acceptToken", null);
        change(quote, anna, NOON, "update", before, Map.of("status", "sent", "acceptToken", "segreto"));

        mvc.perform(get("/api/records/{id}/timeline", company.getId()).param("kinds", "change").header("Accept-Language", "it")
                        .with(withKey(apiKey(everything(PermScope.ALL))))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].origin.objectKey").value("quote"))
                .andExpect(jsonPath("$.items[0].data.changes.length()").value(1))
                .andExpect(jsonPath("$.items[0].data.changes[0].from").value("Bozza"))
                .andExpect(jsonPath("$.items[0].data.changes[0].to").value("Inviato"));
        String history = mvc.perform(get("/api/records/quote/{id}/history", quote.getId()).with(as(anna))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(history.contains("Inviato") && !history.contains("segreto"), history);
        assertEquals(List.of(), items(user(everything(PermScope.ALL, "quote")), company, "change"));
    }

    // le impostazioni lasciano mostrare qualunque campo, ma con quel codice si accetta il preventivo al posto del cliente
    @Test
    void theAcceptanceLinkStaysPrivateEvenIfItsFieldIsShown() throws Exception {
        User anna = user(everything(PermScope.ALL));
        Record company = company(anna, "Rossi");
        Record quote = record("quote", anna, "number", "2026-16", "acceptToken", "segreto", "company", company.getId().toString());
        change(quote, anna, NOON, "update", Map.of("acceptToken", "segreto di prima", "status", "draft"),
                Map.of("acceptToken", "segreto", "status", "sent"));
        String field = " where key = 'acceptToken' and object_type_id = '" + quote.getObjectType().getId() + "'";
        int order = jdbc.queryForObject("select sort_order from field_def" + field, Integer.class);
        jdbc.update("update field_def set is_hidden = false, show_in_list = true, sort_order = -1" + field);
        try {
            for (String address : List.of("/api/records/" + company.getId() + "/related", "/api/records/quote/" + quote.getId() + "/history",
                    "/api/records/" + company.getId() + "/timeline?kinds=change")) {
                String answer = mvc.perform(get(address).with(as(anna))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                assertTrue((answer.contains("2026-16") || answer.contains("Inviato")) && !answer.contains("segreto"), address + " " + answer);
            }
        } finally {
            jdbc.update("update field_def set is_hidden = true, show_in_list = false, sort_order = " + order + field);
        }
    }

    // il collegamento sta nel suo record e lo vede, il nome di un record altrui no
    @Test
    void aChangeNamesOnlyTheRecordsThatCanBeRead() throws Exception {
        User anna = user(everything(PermScope.OWN));
        Record contact = contact(anna, "Mario", null);
        Record hers = company(anna, "Rossi");
        Record others = company(user(), "Ditta riservata");
        change(contact, anna, NOON, "update", Map.of("company", others.getId().toString()), Map.of("company", hers.getId().toString()));

        assertEquals(List.of(new HistoryEntry.Change("Azienda", "non visibile", "Rossi")),
                items(anna, contact, "change").getFirst().data().get("changes"));
        mvc.perform(get("/api/records/contact/{id}/history", contact.getId()).with(as(anna))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].changes[0].from").value("non visibile"))
                .andExpect(jsonPath("$.items[0].changes[0].to").value("Rossi"));
        User boss = user(everything(PermScope.ALL));
        assertEquals(List.of(new HistoryEntry.Change("Azienda", "Ditta riservata", "Rossi")),
                items(boss, contact, "change").getFirst().data().get("changes"));
    }

    // l'esito si legge dal cliente anche senza poter aprire l'evento del calendario, che però resta sconosciuto
    @Test
    void anOutcomeLeadsToItsEventOnlyWhoCanReadIt() {
        User anna = user(everything(PermScope.ALL));
        Record contact = contact(anna, "Mario", null);
        Record event = record("calendar_event", anna, "name", "Sopralluogo", "contact", contact.getId().toString(), "start", "2026-03-02T12:00:00Z");
        ActivityView written = activityService.create(actor(anna),
                new ActivityDto("meeting", null, null, null, null, null, null, "done", null, event.getId(), null), null);
        assertEquals(event.getId(), written.eventId());

        User reader = user(everything(PermScope.ALL, "calendar_event"));
        assertEquals(written.id(), items(reader, contact).getFirst().id());
        assertNull(items(reader, contact).getFirst().data().get("eventId"));
        assertNull(activityService.view(actor(reader), written.id()).eventId());

        event.setDeleted(true);
        records.save(event);
        assertNull(items(anna, contact).getFirst().data().get("eventId"));
        assertNull(activityService.view(actor(anna), written.id()).eventId());
    }
}
