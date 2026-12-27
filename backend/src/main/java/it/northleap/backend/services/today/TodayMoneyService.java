package it.northleap.backend.services.today;

import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Le tre righe di "Soldi" e l'elenco di fatture dietro ognuna
@Service
@RequiredArgsConstructor
public class TodayMoneyService {

    private final NamedParameterJdbcTemplate jdbc;
    private final TodayScope scope;
    private final TodayQuery query;

    private record Invoice(UUID id, String title, String number, String at, BigDecimal amount, String company,
                           String contact, boolean overdue, long total) {
    }

    // vuoto senza permesso di lettura sulle fatture
    public Optional<TodayMoney> money(Actor actor, ZonedDateTime now) {
        return scope.read(actor, "invoice").map(invoices -> jdbc.queryForObject(
                InvoiceSql.cte(invoices)
                        + "SELECT coalesce(sum(i.amount) FILTER (WHERE " + InvoiceSql.OPEN + "), 0) AS to_collect, "
                        + "coalesce(sum(i.amount) FILTER (WHERE " + InvoiceSql.OVERDUE + "), 0) AS overdue, "
                        + "count(*) FILTER (WHERE " + InvoiceSql.OVERDUE + " AND NOT i.credit) AS overdue_count, "
                        + "coalesce(sum(i.amount) FILTER (WHERE " + InvoiceSql.ISSUED_BETWEEN + "), 0) AS invoiced "
                        + InvoiceSql.FROM,
                params(invoices, now),
                (rs, n) -> new TodayMoney(rs.getBigDecimal("to_collect"), rs.getBigDecimal("overdue"),
                        rs.getLong("overdue_count"), rs.getBigDecimal("invoiced"))));
    }

    public static boolean isList(String key) {
        return List.of("toCollect", "overdue", "invoiced").contains(key);
    }

    public Optional<TodayBlock> list(String key, Actor actor, ZonedDateTime now) {
        String where = switch (key) {
            case "toCollect" -> InvoiceSql.OPEN;
            case "overdue" -> InvoiceSql.OVERDUE;
            default -> InvoiceSql.ISSUED_BETWEEN;
        };
        String at = "invoiced".equals(key) ? "i.issued" : "i.due";
        return scope.read(actor, "invoice").map(invoices -> {
            Map<String, Object> params = params(invoices, now);
            params.put("limit", TodayQuery.ALL_ROWS);
            List<Invoice> rows = jdbc.query(InvoiceSql.cte(invoices)
                            + "SELECT i.id, i.title, i.number, " + at + " AS at, i.amount, i.company, i.contact, "
                            + "(" + InvoiceSql.OVERDUE + ") AS overdue, count(*) OVER () AS total "
                            + InvoiceSql.FROM + "WHERE " + where + " ORDER BY at, i.number, i.id LIMIT :limit",
                    params,
                    (rs, n) -> new Invoice(rs.getObject("id", UUID.class), rs.getString("title"),
                            rs.getString("number"), rs.getString("at"), rs.getBigDecimal("amount"),
                            rs.getString("company"), rs.getString("contact"), rs.getBoolean("overdue"),
                            rs.getLong("total")));
            var customers = query.customers(actor, rows.stream()
                    .flatMap(r -> java.util.stream.Stream.of(r.company(), r.contact())).toList());
            List<TodayItem> items = rows.stream()
                    .map(r -> new TodayItem(r.id(), "invoice", r.title(),
                            r.title().equals(r.number()) ? null : r.number(), r.at(), r.amount(),
                            TodayQuery.customer(customers, r.company(), r.contact()), r.overdue(), false, null))
                    .toList();
            return new TodayBlock(key, rows.isEmpty() ? 0 : rows.getFirst().total(), items);
        });
    }

    private Map<String, Object> params(TodayScope.Scoped invoices, ZonedDateTime now) {
        LocalDate month = now.toLocalDate().withDayOfMonth(1);
        Map<String, Object> params = new java.util.HashMap<>();
        params.put("invoiceType", invoices.typeId());
        if (invoices.owner() != null) {
            params.put("invoiceOwner", invoices.owner());
        }
        params.put("zone", now.getZone().getId());
        params.put("today", now.toLocalDate().toString());
        params.put("from", month.toString());
        params.put("to", month.plusMonths(1).toString());
        return params;
    }
}
