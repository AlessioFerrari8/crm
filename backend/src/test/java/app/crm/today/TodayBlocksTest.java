package app.crm.today;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.Role;
import app.crm.entities.User;
import app.crm.services.today.TodayBlock;
import app.crm.services.today.TodayItem;
import app.crm.services.today.TodayResponse;
import app.crm.services.today.TodayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Ogni test usa un anno suo: con scope ALL si vedono anche i record degli altri, che così non cadono nella finestra
class TodayBlocksTest extends WebTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired private TodayService today;

    private static ZonedDateTime at(String local) {
        return java.time.LocalDateTime.parse(local).atZone(ROME);
    }

    private Role work(PermScope scope) {
        return role(rw("task", scope), rw("reminder", scope), rw("calendar_event", scope), rw("ticket", scope),
                rw("lead", scope), rw("quote", scope), rw("contract", scope), rw("subscription", scope),
                rw("company", scope), rw("contact", scope));
    }

    private TodayResponse load(User user, ZonedDateTime now) {
        return today.today(actor(user), now);
    }

    private static TodayBlock block(TodayResponse response, String key) {
        return response.blocks().stream().filter(b -> b.key().equals(key)).findFirst()
                .orElse(new TodayBlock(key, 0, List.of()));
    }

    private static List<String> titles(TodayResponse response, String key) {
        return block(response, key).items().stream().map(TodayItem::title).toList();
    }

    @Test
    void lateAndTodayFollowTheLocalDayAroundMidnight() {
        User anna = user("Anna Verdi", work(PermScope.OWN));
        // 22:30Z è le 23:30 del 10 a Roma, 23:30Z è già le 00:30 dell'11
        record("task", anna, "title", "Sera", "dueDate", "2031-03-10T22:30:00Z");
        record("task", anna, "title", "Dopo mezzanotte", "dueDate", "2031-03-10T23:30:00Z");

        TodayResponse before = load(anna, at("2031-03-10T23:30:00"));
        assertEquals(List.of("Sera"), titles(before, "today"));
        assertEquals(List.of(), titles(before, "late"));
        assertEquals(List.of("Dopo mezzanotte"), titles(before, "upcoming"));

        TodayResponse after = load(anna, at("2031-03-11T00:30:00"));
        assertEquals(List.of("Sera"), titles(after, "late"));
        assertTrue(block(after, "late").items().getFirst().overdue());
        assertEquals(List.of("Dopo mezzanotte"), titles(after, "today"));
        assertEquals("Anna", after.greetingName());
    }

    @Test
    void onlyOpenWorkOfMineIsListed() {
        User me = user("Marco", work(PermScope.ALL));
        User other = user("Altro", work(PermScope.ALL));
        String day = "2032-05-04T09:00:00Z";
        record("task", me, "title", "Mia senza stato", "dueDate", day);
        record("task", me, "title", "Mia chiusa", "dueDate", day, "status", "done");
        record("task", me, "title", "Passata a un altro", "dueDate", day, "assignee", other.getId().toString());
        record("task", other, "title", "Assegnata a me", "dueDate", "2032-05-04T10:00:00Z",
                "assignee", me.getId().toString(), "status", "todo");
        record("task", other, "title", "Di un altro", "dueDate", day);
        Record deleted = record("task", me, "title", "Cancellata", "dueDate", day);
        deleted.setDeleted(true);
        records.save(deleted);
        record("task", me, "title", "Data scritta male", "dueDate", "domani");
        record("reminder", me, "title", "Promemoria", "dueAt", "2032-05-04T11:00:00Z", "done", false);
        record("reminder", me, "title", "Promemoria fatto", "dueAt", day, "done", true);
        record("reminder", me, "title", "Copia di un'attività", "dueAt", day, "sourceObject", "task");

        TodayResponse response = load(me, at("2032-05-04T08:00:00"));

        assertEquals(List.of("Mia senza stato", "Assegnata a me", "Promemoria"), titles(response, "today"));
        assertTrue(block(response, "today").items().stream().allMatch(TodayItem::canComplete));
    }

    @Test
    void fiveRowsAndTheFullCount() {
        User me = user("Marco", work(PermScope.OWN));
        for (int i = 1; i <= 8; i++) {
            record("task", me, "title", "T" + i, "dueDate", "2033-01-0" + i + "T09:00:00Z");
        }

        TodayResponse response = load(me, at("2033-02-01T09:00:00"));

        assertEquals(8, block(response, "late").total());
        assertEquals(List.of("T1", "T2", "T3", "T4", "T5"), titles(response, "late"));
        assertEquals(8, today.list("late", actor(me), at("2033-02-01T09:00:00")).items().size());
    }

    // con "Solo i propri" quello che mi hanno assegnato è lavoro mio, e lo posso chiudere
    @Test
    void ownScopeShowsTheWorkAssignedToMe() {
        User me = user("Marco", work(PermScope.OWN));
        User other = user("Altro");
        String mine = me.getId().toString();
        record("task", other, "title", "Attività passata a me", "dueDate", "2033-05-04T09:00:00Z", "assignee", mine);
        record("calendar_event", other, "title", "Evento per me", "start", "2033-05-04T09:00:00Z", "assignee", mine);

        TodayResponse response = load(me, at("2033-05-04T08:00:00"));

        assertEquals(List.of("Attività passata a me"), titles(response, "today"));
        assertTrue(block(response, "today").items().getFirst().canComplete());
        assertEquals(List.of("Evento per me"), titles(response, "appointments"));
    }

    @Test
    void ownScopeNeverShowsRecordsOfOthers() {
        User me = user("Marco", work(PermScope.OWN));
        User other = user("Altro");
        record("task", other, "title", "Di un altro", "dueDate", "2034-05-04T09:00:00Z");
        record("ticket", other, "subject", "Ticket altrui", "status", "open");
        record("lead", other, "name", "Lead altrui", "status", "new");
        record("calendar_event", other, "title", "Evento altrui", "start", "2034-05-04T09:00:00Z");

        assertEquals(List.of(), load(me, at("2034-05-04T08:00:00")).blocks());
    }

    @Test
    void withoutReadPermissionTheBlockIsAbsent() {
        User me = user("Marco", role(ro("contact", PermScope.ALL)));
        record("task", me, "title", "Non leggibile", "dueDate", "2035-05-04T09:00:00Z");
        record("lead", me, "name", "Lead", "status", "new");

        TodayResponse response = load(me, at("2035-05-04T08:00:00"));

        assertEquals(List.of(), response.blocks());
        assertNull(response.money());
        assertEquals(List.of(), response.canCreate());
    }

    @Test
    void readOnlyUsersCannotComplete() {
        User me = user("Marco", role(ro("task", PermScope.OWN)));
        record("task", me, "title", "Solo lettura", "dueDate", "2036-05-04T09:00:00Z");

        TodayItem item = block(load(me, at("2036-05-04T08:00:00")), "today").items().getFirst();

        assertFalse(item.canComplete());
    }

    @Test
    void appointmentsOfTodayWithPlaceAndAllDay() {
        User me = user("Marco", work(PermScope.ALL));
        User other = user("Altro");
        record("calendar_event", me, "title", "Visita", "start", "2037-06-10T13:00:00Z", "location", "Via Roma 1");
        record("calendar_event", me, "title", "Tutto il giorno", "start", "2037-06-09T22:00:00Z", "allDay", true);
        record("calendar_event", null, "title", "Prenotazione", "start", "2037-06-10T10:00:00+02:00");
        record("calendar_event", me, "title", "Fiera", "start", "2037-06-08T07:00:00Z", "end", "2037-06-11T16:00:00Z");
        record("calendar_event", me, "title", "Ieri", "start", "2037-06-09T07:00:00Z", "end", "2037-06-09T08:00:00Z");
        record("calendar_event", other, "title", "Di un altro", "start", "2037-06-10T09:00:00Z");
        // l'automazione copia in calendario le attività con scadenza: se ne mostra una sola
        record("task", me, "title", "Chiamare Rossi", "dueDate", "2037-06-10T15:00:00Z");
        record("calendar_event", null, "title", "Chiamare Rossi", "start", "2037-06-10T15:00:00Z");

        TodayResponse response = load(me, at("2037-06-10T08:00:00"));

        assertEquals(List.of("Fiera", "Tutto il giorno", "Prenotazione", "Visita"), titles(response, "appointments"));
        List<TodayItem> items = block(response, "appointments").items();
        assertEquals("2037-06-10", items.get(1).at());
        assertEquals("Via Roma 1", items.get(3).subtitle());
        assertFalse(items.get(0).overdue());
        assertEquals(List.of("Chiamare Rossi"), titles(response, "today"));
    }

    @Test
    void whoIsWaitingForAnAnswer() {
        User me = user("Marco", work(PermScope.OWN));
        User other = user("Altro");
        record("ticket", me, "subject", "Senza assegnatario", "status", "open", "receivedAt", "2038-01-02T09:00:00Z");
        record("ticket", me, "subject", "Mio", "status", "open", "assignee", me.getId().toString(),
                "receivedAt", "2038-01-03T09:00:00Z");
        record("ticket", me, "subject", "Di un collega", "status", "open", "assignee", other.getId().toString());
        record("ticket", me, "subject", "Risolto", "status", "resolved");
        record("lead", me, "name", "Lead nuovo", "title", "Lead nuovo", "status", "new");
        record("lead", me, "title", "Lead sentito", "status", "contacted");
        record("quote", me, "number", "PREV-1", "title", "Fermo da 8 giorni", "status", "sent",
                "sentAt", "2038-03-02T09:00:00Z", "total", 1200.5);
        record("quote", me, "title", "Di 7 giorni", "status", "sent", "sentAt", "2038-03-03T09:00:00Z");
        record("quote", me, "title", "Accettato", "status", "sent", "sentAt", "2038-01-01T09:00:00Z",
                "acceptedAt", "2038-01-05T09:00:00Z");
        record("quote", me, "title", "Bozza", "status", "draft", "quoteDate", "2038-01-01");

        List<TodayItem> items = block(load(me, at("2038-03-10T08:00:00")), "waiting").items();

        // il lead nasce adesso, prima di tutte le date del 2038
        assertEquals(List.of("Lead nuovo", "Senza assegnatario", "Mio", "Fermo da 8 giorni"),
                items.stream().map(TodayItem::title).toList());
        assertEquals("1200.50", items.get(3).amount().toPlainString());
        assertEquals("PREV-1", items.get(3).subtitle());
        assertFalse(items.get(1).overdue());
    }

    @Test
    void theNextSevenDays() {
        User me = user("Marco", work(PermScope.OWN));
        record("task", me, "title", "Attività", "dueDate", "2039-07-02T09:00:00Z");
        record("calendar_event", me, "title", "Evento", "start", "2039-07-03T09:00:00Z");
        record("contract", me, "title", "Contratto", "endDate", "2039-07-04", "status", "active");
        record("subscription", me, "name", "Rinnovo", "renewalDate", "2039-07-08", "status", "active");
        record("subscription", me, "name", "Disdetto", "renewalDate", "2039-07-03", "status", "cancelled");
        record("contract", me, "title", "Chiuso", "endDate", "2039-07-04", "status", "terminated");
        record("task", me, "title", "Fra otto giorni", "dueDate", "2039-07-09T09:00:00Z");
        record("task", me, "title", "Di oggi", "dueDate", "2039-07-01T09:00:00Z");

        TodayResponse response = load(me, at("2039-07-01T08:00:00"));

        assertEquals(List.of("Attività", "Evento", "Contratto", "Rinnovo"), titles(response, "upcoming"));
        assertEquals("2039-07-04", block(response, "upcoming").items().get(2).at());
    }

    @Test
    void theCustomerIsShownOnlyToWhoCanReadIt() {
        User me = user("Marco", work(PermScope.OWN));
        Record company = record("company", me, "name", "Rossi Srl");
        Record contact = record("contact", me, "name", "Luca Rossi");
        record("task", me, "title", "Azienda", "dueDate", "2040-01-01T09:00:00Z",
                "company", company.getId().toString(), "contact", contact.getId().toString());
        record("task", me, "title", "Sparita", "dueDate", "2040-01-01T10:00:00Z",
                "company", UUID.randomUUID().toString());

        List<TodayItem> items = block(load(me, at("2040-01-01T08:00:00")), "today").items();
        assertNotNull(items.get(0).customer());
        assertEquals("Rossi Srl", items.get(0).customer().title());
        assertNull(items.get(1).customer());

        User blind = user("Cieco", role(rw("task", PermScope.OWN)));
        record("task", blind, "title", "Senza cliente", "dueDate", "2040-01-01T09:00:00Z",
                "company", company.getId().toString());
        assertNull(block(load(blind, at("2040-01-01T08:00:00")), "today").items().getFirst().customer());
    }
}
