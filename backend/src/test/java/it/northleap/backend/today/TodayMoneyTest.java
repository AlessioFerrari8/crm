package it.northleap.backend.today;

import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import it.northleap.backend.services.today.TodayItem;
import it.northleap.backend.services.today.TodayMoney;
import it.northleap.backend.services.today.TodayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TodayMoneyTest extends WebTestBase {

    @Autowired private TodayService today;

    private static ZonedDateTime at(String local) {
        return LocalDateTime.parse(local).atZone(ZoneId.of("Europe/Rome"));
    }

    private User accountant() {
        return user("Conti", role(rw("invoice", PermScope.OWN)));
    }

    private Record invoice(User owner, String number, String status, String issued, String due, Object total) {
        return record("invoice", owner, "number", number, "status", status, "issueDate", issued, "dueDate", due,
                "total", total);
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "atteso " + expected + ", trovato " + actual);
    }

    private List<String> numbers(String list, User user, ZonedDateTime now) {
        return today.list(list, actor(user), now).items().stream().map(TodayItem::title).toList();
    }

    @Test
    void draftsPaidOverdueAndCreditNotes() {
        User me = accountant();
        invoice(me, "F1", "sent", "2041-03-01", "2041-03-31", 1000);
        invoice(me, "F2", "sent", "2041-02-10", "2041-03-09", 500.25);
        invoice(me, "F3", "overdue", "2041-01-10", "2041-02-10", "300");
        invoice(me, "F4", "draft", "2041-03-02", "2041-01-01", 9999);
        invoice(me, "F5", "paid", "2041-03-03", "2041-03-04", 200);
        // scade oggi: non ancora scaduta
        // con entrambi vince il totale: "amount" è il vecchio campo, non più mostrato
        record("invoice", me, "number", "F6", "status", "sent", "issueDate", "2041-03-05", "dueDate", "2041-03-10",
                "total", 40, "amount", 999);
        // senza totale vale l'importo scritto a mano
        record("invoice", me, "number", "F7", "status", "sent", "issueDate", "2041-03-05", "amount", 60);
        // nota di credito senza scadenza sua: scala lo scaduto della fattura che rettifica
        Record f2 = records.findAll().stream().filter(r -> "F2".equals(r.getData().get("number"))
                && me.getId().equals(r.getOwnerId())).findFirst().orElseThrow();
        record("invoice", me, "number", "NC1", "status", "sent", "issueDate", "2041-03-06", "documentType", "TD04",
                "total", 100.25, "originalInvoice", f2.getId().toString());

        TodayMoney money = today.today(actor(me), at("2041-03-10T12:00:00")).money();

        assertAmount("1800.00", money.toCollect());
        assertAmount("700.00", money.overdue());
        assertEquals(2, money.overdueCount());
        // F1 + F5 + F6 + F7 - NC1
        assertAmount("1199.75", money.invoicedThisMonth());

        ZonedDateTime now = at("2041-03-10T12:00:00");
        assertEquals(List.of("F3", "F2", "NC1"), numbers("overdue", me, now).stream().sorted(
                java.util.Comparator.comparing(n -> List.of("F3", "F2", "NC1").indexOf(n))).toList());
        assertEquals(6, today.list("toCollect", actor(me), now).total());
        assertEquals(List.of("F1", "F5", "F6", "F7", "NC1"),
                numbers("invoiced", me, now).stream().sorted().toList());
    }

    @Test
    void theMonthIsTheOneOfTheIssueDateInLocalTime() {
        User me = accountant();
        invoice(me, "M1", "sent", "2042-03-31", "2042-06-30", 100);
        invoice(me, "M2", "sent", "2042-04-01", "2042-06-30", 7);

        assertAmount("100", today.today(actor(me), at("2042-03-31T23:30:00")).money().invoicedThisMonth());
        // in UTC sarebbe ancora marzo
        assertAmount("7", today.today(actor(me), at("2042-04-01T00:30:00")).money().invoicedThisMonth());
    }

    @Test
    void ownScopeCountsOnlyMineAndNoPermissionMeansNoMoney() {
        User me = accountant();
        User other = accountant();
        invoice(other, "X1", "sent", "2043-01-01", "2043-01-02", 5000);

        assertAmount("0", today.today(actor(me), at("2043-01-15T12:00:00")).money().toCollect());

        User sales = user("Vendite", role(ro("contact", PermScope.ALL)));
        assertNull(today.today(actor(sales), at("2043-01-15T12:00:00")).money());
        assertEquals(0, today.list("overdue", actor(sales), at("2043-01-15T12:00:00")).total());
    }
}
