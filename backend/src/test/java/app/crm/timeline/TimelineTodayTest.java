package app.crm.timeline;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.modules.ModuleSwitchService;
import app.crm.services.today.TodayBlock;
import app.crm.services.today.TodayItem;
import app.crm.services.today.TodayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// "Com'è andata?" e "Da ricontattare" nella pagina Oggi. Chi vede solo i propri non incontra i record degli altri test
class TimelineTodayTest extends TimelineTestBase {

    @Autowired private TodayService today;
    @Autowired private SummaryService summaries;
    @Autowired private ModuleSwitchService switches;

    private static ZonedDateTime at(String local) {
        return LocalDateTime.parse(local).atZone(ZoneId.of("Europe/Rome"));
    }

    private List<TodayItem> items(User who, String key, ZonedDateTime now) {
        return today.today(actor(who), now).blocks().stream().filter(b -> b.key().equals(key)).map(TodayBlock::items).findFirst().orElse(List.of());
    }

    private List<String> titles(User who, String key, ZonedDateTime now) {
        return today.list(key, actor(who), now).items().stream().map(TodayItem::title).toList();
    }

    private Record event(User owner, String title, String start, String end, Object... more) {
        Object[] data = new Object[6 + more.length];
        System.arraycopy(new Object[]{"name", title, "start", start, "end", end}, 0, data, 0, 6);
        System.arraycopy(more, 0, data, 6, more.length);
        return record("calendar_event", owner, data);
    }

    @Test
    void finishedMeetingsWithACustomerAskHowTheyWent() {
        ZonedDateTime now = at("2041-03-10T12:00:00");
        User anna = user(everything(PermScope.OWN));
        User other = user();
        String rossi = company(anna, "Rossi").getId().toString();
        String others = company(other, "Altrui").getId().toString();
        String lead = record("lead", anna, "name", "Dal sito").getId().toString();

        event(anna, "Sopralluogo", "2041-03-10T08:00:00Z", "2041-03-10T09:00:00Z", "company", rossi);
        event(anna, "Richiesta", "2041-03-09T08:00:00Z", "2041-03-09T09:00:00Z", "about", lead);
        event(other, "Passata a me", "2041-03-09T10:00:00Z", "2041-03-09T11:00:00Z", "company", others, "assignee", anna.getId().toString());
        event(anna, "Fiera", "2041-03-07T23:00:00Z", null, "company", rossi, "allDay", true);
        event(anna, "In corso", "2041-03-10T10:30:00Z", "2041-03-10T11:30:00Z", "company", rossi);
        event(anna, "Domani", "2041-03-11T08:00:00Z", "2041-03-11T09:00:00Z", "company", rossi);
        event(anna, "Otto giorni fa", "2041-03-02T08:00:00Z", "2041-03-02T09:00:00Z", "company", rossi);
        event(anna, "Dentista", "2041-03-09T08:00:00Z", "2041-03-09T09:00:00Z");
        event(other, "Di un collega", "2041-03-09T08:00:00Z", "2041-03-09T09:00:00Z", "company", rossi);
        Record trashed = event(anna, "Cestinata", "2041-03-09T08:00:00Z", "2041-03-09T09:00:00Z", "company", rossi);
        trashed.setDeleted(true);
        records.save(trashed);
        Record told = event(anna, "Raccontata", "2041-03-09T08:00:00Z", "2041-03-09T09:00:00Z", "company", rossi);
        Activity outcome = tx.execute(s -> activityService.record(new NewActivity("meeting", null, "in_person", "Raccontata", null, null, NOON, null,
                "done", "done", "manual", anna.getId(), anna.getName(), told.getId(), List.of())));

        List<TodayItem> items = items(anna, "outcome", now);
        assertEquals(List.of("Fiera", "Richiesta", "Passata a me", "Sopralluogo"), items.stream().map(TodayItem::title).toList());
        assertEquals("2041-03-08", items.getFirst().at());
        assertEquals("Rossi", items.getLast().customer().title());
        // la riunione è mia, il cliente no: si sa che c'è stata e basta
        assertNull(items.get(2).customer());
        assertEquals(List.of(false), items.stream().map(TodayItem::overdue).distinct().toList());

        jdbc.update("update activity set is_deleted = true where id = ?", outcome.getId());
        assertEquals(5, items(anna, "outcome", now).size());
    }

    @Test
    void theOutcomeIsAskedOnlyToWhoCanWriteIt() {
        ZonedDateTime now = at("2042-03-10T12:00:00");
        Perm company = rw("company", PermScope.OWN), calendar = rw("calendar_event", PermScope.OWN);
        User writes = user(role(company, calendar, rw("activity", PermScope.OWN)));
        User onlyReads = user(role(company, calendar, ro("activity", PermScope.OWN)));
        User withoutCalendar = user(role(company, rw("activity", PermScope.OWN)));
        for (User who : List.of(writes, onlyReads, withoutCalendar)) {
            event(who, "Sopralluogo", "2042-03-10T08:00:00Z", "2042-03-10T09:00:00Z", "company", company(who, "Rossi").getId().toString());
        }
        assertEquals(List.of("Sopralluogo"), titles(writes, "outcome", now));
        assertEquals(List.of(), titles(onlyReads, "outcome", now));
        assertEquals(List.of(), titles(withoutCalendar, "outcome", now));
    }

    @Test
    void customersWithAnOpenDealAndNobodyCallingAreToRecontact() {
        ZonedDateTime now = at("2043-06-20T10:00:00");
        User anna = user(everything(PermScope.OWN));
        User other = user(everything(PermScope.ALL));

        Record silent = company(anna, "Zitta");
        deal(anna, silent, "Tetto", "proposal", "amount", 4500);
        deal(anna, silent, "Tetto vecchio", "lost");
        call(anna, Instant.parse("2043-05-01T10:00:00Z"), "di maggio", silent);
        call(anna, Instant.parse("2043-02-01T10:00:00Z"), "di febbraio", silent);
        Record never = company(anna, "Mai sentita");
        quote(anna, "company", never, "2043-03-01T10:00:00Z", "sent");
        Record person = contact(anna, "Privato", null);
        quote(anna, "contact", person, "2043-06-01T10:00:00Z", "sent");

        // sentita da poco: lei, una sua persona, un ticket arrivato da lei, il preventivo appena mandato
        Record called = company(anna, "Chiamata");
        deal(anna, called, "Gronda", "proposal");
        call(anna, Instant.parse("2043-06-15T10:00:00Z"), "la settimana scorsa", contact(anna, "Mario", called));
        Record wrote = company(anna, "Ha scritto");
        deal(anna, wrote, "Muro", null);
        record("ticket", anna, "subject", "Aiuto", "fromEmail", "a@b.it", "receivedAt", "2043-06-18T10:00:00Z", "company", wrote.getId().toString());
        quote(anna, "company", company(anna, "Preventivo di ieri"), "2043-06-19T10:00:00Z", "sent");
        // un passo già previsto, anche scaduto o su una sua persona
        Record planned = company(anna, "Da richiamare");
        deal(anna, planned, "Cappotto", "prospect");
        record("task", anna, "name", "Richiamare", "status", "todo", "dueDate", "2043-06-10", "contact", contact(anna, "Lucia", planned).getId().toString());
        Record meeting = company(anna, "Riunione");
        deal(anna, meeting, "Scala", "prospect");
        event(anna, "Sopralluogo", "2043-06-25T08:00:00Z", null, "company", meeting.getId().toString());
        // niente di aperto
        deal(anna, company(anna, "Vinta"), "Bagno", "won");
        quote(anna, "company", company(anna, "Bozza"), "2043-03-01T10:00:00Z", "draft");
        Record trashed = deal(anna, company(anna, "Trattativa nel cestino"), "Porta", "proposal");
        trashed.setDeleted(true);
        records.save(trashed);
        // di altri: il cliente, o la trattativa
        deal(anna, company(other, "Cliente altrui"), "Tenda", "proposal");
        deal(other, company(anna, "Trattativa altrui"), "Cancello", "proposal");

        List<TodayItem> items = items(anna, "recontact", now);
        assertEquals(List.of("Privato", "Mai sentita", "Zitta"), items.stream().map(TodayItem::title).toList());
        assertEquals(new TodayItem(person.getId(), "contact", "Privato", "Preventivo P-Privato", "2043-06-01T10:00:00Z", null, null, false, false, null),
                items.getFirst());
        assertEquals("Opportunità Tetto", items.getLast().subtitle());
        assertEquals(new BigDecimal("4500.00"), items.getLast().amount());
        // lo stesso prossimo passo della scheda
        assertEquals("Richiamare", summaries.summary(actor(anna), planned.getId()).nextStep().title());

        // appena lo si chiama esce, e dopo due settimane di silenzio torna
        call(anna, Instant.parse("2043-06-20T07:00:00Z"), "oggi", silent);
        assertEquals(List.of("Privato", "Mai sentita"), titles(anna, "recontact", now));
        assertTrue(titles(anna, "recontact", now.plusDays(15)).contains("Zitta"));
    }

    private Record deal(User owner, Record customer, String name, String stage, Object... more) {
        Record deal = record("opportunity", owner, "name", name, "company", customer.getId().toString());
        for (int i = 0; i < more.length; i += 2) deal.getData().put((String) more[i], more[i + 1]);
        deal.setStatus(stage);
        return records.save(deal);
    }

    private void quote(User owner, String field, Record customer, String sentAt, String status) {
        record("quote", owner, "number", "P-" + customer.getTitle(), field, customer.getId().toString(), "sentAt", sentAt, "status", status);
    }

    @Test
    void recontactingNeedsToKnowWhatWasSaid() throws Exception {
        Perm company = rw("company", PermScope.OWN), activity = ro("activity", PermScope.OWN), quote = ro("quote", PermScope.OWN);
        User reads = user(role(company, activity, quote));
        User withoutActivities = user(role(company, quote));
        User withoutDeals = user(role(company, activity));
        User withoutCustomers = user(role(activity, quote));
        for (User who : List.of(reads, withoutActivities, withoutDeals, withoutCustomers)) {
            quote(who, "company", company(who, "Rossi"), "2020-03-01T10:00:00Z", "sent");
        }
        mvc.perform(get("/api/today/recontact").with(as(reads))).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].title").value("Rossi"));
        for (User who : List.of(withoutActivities, withoutDeals, withoutCustomers)) {
            mvc.perform(get("/api/today/recontact").with(as(who))).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        }
        mvc.perform(get("/api/today/recontact").with(anonymous())).andExpect(status().isUnauthorized());
    }

    @Test
    void whatIsOffIsNotAskedFor() {
        ZonedDateTime now = at("2044-03-10T12:00:00");
        User anna = user(everything(PermScope.OWN));
        Record rossi = company(anna, "Rossi");
        event(anna, "Sopralluogo", "2044-03-10T08:00:00Z", "2044-03-10T09:00:00Z", "company", rossi.getId().toString());
        deal(anna, rossi, "Tetto", "proposal");
        quote(anna, "company", company(anna, "Bianchi"), "2044-01-10T08:00:00Z", "sent");
        User owner = user(systemRole("owner"));
        try {
            assertEquals(List.of("Sopralluogo"), titles(anna, "outcome", now));
            assertEquals(2, titles(anna, "recontact", now).size());
            tx.executeWithoutResult(s -> switches.apply(actor(owner), Map.of("channel_meetings", false, "leads", false), null));
            assertEquals(List.of(), titles(anna, "outcome", now));
            assertEquals(List.of("Bianchi"), titles(anna, "recontact", now));
            tx.executeWithoutResult(s -> switches.apply(actor(owner), Map.of("quotes", false), null));
            assertEquals(List.of(), titles(anna, "recontact", now));
        } finally {
            tx.executeWithoutResult(s -> switches.apply(actor(owner), Map.of("channel_meetings", true, "leads", true, "quotes", true), null));
        }
    }
}
