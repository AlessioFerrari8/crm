package it.northleap.backend.services;

import it.northleap.backend.dtos.ActivityPoint;
import it.northleap.backend.dtos.PipelinePoint;
import it.northleap.backend.dtos.RevenuePoint;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import it.northleap.backend.today.WebTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Utenti con scope OWN: ognuno conta solo i record creati qui
class AnalyticsServiceTest extends WebTestBase {

    @Autowired private AnalyticsService analytics;

    private final ZonedDateTime now = ZonedDateTime.now(ZoneId.of("Europe/Rome"));

    private String month(int back) {
        return java.time.YearMonth.from(now).minusMonths(back).toString();
    }

    @Test
    void revenueByIssueMonthWithoutDraftsNetOfCreditNotes() {
        User me = user("Conti", role(ro("invoice", PermScope.OWN)));
        record("invoice", me, "status", "sent", "issueDate", month(0) + "-01", "total", 100.10);
        record("invoice", me, "status", "paid", "issueDate", month(1) + "-15", "total", 50);
        record("invoice", me, "status", "draft", "issueDate", month(0) + "-02", "total", 999);
        record("invoice", me, "status", "sent", "documentType", "TD04", "issueDate", month(0) + "-03", "total", 30);
        record("invoice", me, "status", "sent", "issueDate", month(9) + "-01", "total", 5);
        record("invoice", user("Altro"), "status", "sent", "issueDate", month(0) + "-01", "total", 7000);

        List<RevenuePoint> points = analytics.revenue(actor(me), now);

        assertEquals(6, points.size());
        assertEquals(month(0), points.get(5).month());
        assertEquals(0, new BigDecimal("70.10").compareTo(points.get(5).fatturato()));
        assertEquals(0, new BigDecimal("50").compareTo(points.get(4).fatturato()));
        assertEquals(0, BigDecimal.ZERO.compareTo(points.get(0).fatturato()));
    }

    @Test
    void pipelineAndActivityCountTheDatabaseRows() {
        User me = user("Vendite", role(ro("opportunity", PermScope.OWN), ro("task", PermScope.OWN)));
        record("opportunity", me, "name", "A", "stage", "prospect");
        record("opportunity", me, "name", "B", "stage", "prospect");
        record("opportunity", me, "name", "C");
        Record gone = record("opportunity", me, "name", "D", "stage", "prospect");
        gone.setDeleted(true);
        records.save(gone);
        record("task", me, "title", "Fatta", "status", "done");
        record("task", me, "title", "Da fare", "status", "todo");

        assertEquals(List.of(new PipelinePoint("n/d", 1), new PipelinePoint("prospect", 2)),
                analytics.pipeline(actor(me)));
        List<ActivityPoint> activity = analytics.activity(actor(me), now);
        assertEquals(new ActivityPoint(month(0), 2, 1), activity.get(5));
    }

    @Test
    void withoutReadPermissionThereAreNoSeries() throws Exception {
        User me = user("Nessuno");

        for (String metric : List.of("revenue", "pipeline", "activity", "efficiency")) {
            mvc.perform(get("/api/analytics/" + metric).with(as(me)))
                    .andExpect(status().isOk())
                    .andExpect(content().json("[]"));
        }
        mvc.perform(get("/api/analytics/revenue")).andExpect(status().isUnauthorized());
    }
}
