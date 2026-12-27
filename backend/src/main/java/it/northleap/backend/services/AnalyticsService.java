package it.northleap.backend.services;

import it.northleap.backend.dtos.ActivityPoint;
import it.northleap.backend.dtos.PipelinePoint;
import it.northleap.backend.dtos.RevenuePoint;
import it.northleap.backend.security.Actor;
import it.northleap.backend.services.today.InvoiceSql;
import it.northleap.backend.services.today.TodayScope;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

// Le serie dei grafici, contate dal database sui record che chi chiede può leggere. Senza permesso sul tipo la serie è
// vuota
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private static final int MONTHS = 6;

    private final TodayScope scope;
    private final NamedParameterJdbcTemplate jdbc;

    // fatturato per mese di emissione: niente bozze, le note di credito sottraggono
    public List<RevenuePoint> revenue(Actor actor, ZonedDateTime now) {
        return scope.read(actor, "invoice").map(invoices -> {
            List<String> months = lastMonths(now);
            Map<String, Object> params = new HashMap<>();
            params.put("invoiceType", invoices.typeId());
            params.put("invoiceOwner", invoices.owner());
            params.put("zone", now.getZone().getId());
            params.put("from", months.getFirst() + "-01");
            params.put("to", YearMonth.from(now).plusMonths(1) + "-01");
            Map<String, BigDecimal> totals = new HashMap<>();
            jdbc.query(InvoiceSql.cte(invoices)
                            + "SELECT left(i.issued, 7) AS month, sum(i.amount) AS total FROM inv i WHERE "
                            + InvoiceSql.ISSUED_BETWEEN + " GROUP BY 1",
                    params, rs -> {
                        totals.put(rs.getString("month"), rs.getBigDecimal("total"));
                    });
            return months.stream().map(m -> new RevenuePoint(m, totals.getOrDefault(m, BigDecimal.ZERO))).toList();
        }).orElse(List.of());
    }

    public List<PipelinePoint> pipeline(Actor actor) {
        return scope.read(actor, "opportunity").map(type -> jdbc.query(
                "SELECT coalesce(status, 'n/d') AS name, count(*) AS total FROM record r "
                        + "WHERE object_type_id = :type AND is_deleted = false AND " + ownedBy(type)
                        + " GROUP BY 1 ORDER BY 1",
                params(type), (rs, n) -> new PipelinePoint(rs.getString("name"), rs.getLong("total")))).orElse(List.of());
    }

    // attività create in ogni mese e quante di quelle sono chiuse
    public List<ActivityPoint> activity(Actor actor, ZonedDateTime now) {
        return scope.read(actor, "task").map(type -> {
            List<String> months = lastMonths(now);
            Map<String, Object> params = params(type);
            params.put("zone", now.getZone().getId());
            params.put("from", YearMonth.parse(months.getFirst()).atDay(1).atStartOfDay(now.getZone())
                    .toOffsetDateTime());
            Map<String, ActivityPoint> found = new HashMap<>();
            jdbc.query("SELECT to_char(created_at AT TIME ZONE :zone, 'YYYY-MM') AS month, count(*) AS total, "
                            + "count(*) FILTER (WHERE lower(status) IN ('done', 'completed', 'completato')) AS done "
                            + "FROM record r WHERE object_type_id = :type AND is_deleted = false AND " + ownedBy(type)
                            + " AND created_at >= :from GROUP BY 1",
                    params, rs -> {
                        String month = rs.getString("month");
                        found.put(month, new ActivityPoint(month, rs.getLong("total"), rs.getLong("done")));
                    });
            return months.stream().map(m -> found.getOrDefault(m, new ActivityPoint(m, 0, 0))).toList();
        }).orElse(List.of());
    }

    private static List<String> lastMonths(ZonedDateTime now) {
        YearMonth current = YearMonth.from(now);
        return IntStream.range(0, MONTHS).mapToObj(i -> current.minusMonths(MONTHS - 1 - i).toString()).toList();
    }

    private static String ownedBy(TodayScope.Scoped type) {
        return type.owner() == null ? "TRUE" : "owner_id = :owner";
    }

    private static Map<String, Object> params(TodayScope.Scoped type) {
        Map<String, Object> params = new HashMap<>();
        params.put("type", type.typeId());
        params.put("owner", type.owner());
        return params;
    }
}
