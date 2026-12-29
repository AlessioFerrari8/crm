package app.crm.timeline;

import app.crm.services.today.TodaySql;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// La nascita dei documenti e delle richieste collegati, con numero, importo e stato di adesso. Il kind è il tipo di record.
// Le vecchie comunicazioni si leggono come sono, alla loro data
@Component
@RequiredArgsConstructor
class RecordSource implements TimelineSource {

    private static final Set<String> KINDS =
            Set.of("quote", "sales_order", "invoice", "ticket", "contract", "delivery_note", "visit_report", "communication");
    private static final String AT = "CASE t.key WHEN 'communication' THEN coalesce(" + TimelineSql.moment("date") + ", r.created_at) "
            + "WHEN 'ticket' THEN coalesce(" + TimelineSql.moment("receivedAt") + ", r.created_at) ELSE r.created_at END";
    private static final String AMOUNT = "coalesce(nullif(" + TodaySql.money("r.data->>'total'") + ", 0), "
            + TodaySql.money("r.data->>'amount'") + ", " + TodaySql.money("r.data->>'value'") + ")";

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Set<String> kinds() {
        return KINDS;
    }

    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        // fra le voci chieste c'è anche "task", che è un tipo di record ma lo dà TaskSource
        Map<String, Object> params = q.params();
        params.put("kinds", KINDS.stream().filter(q.kinds()::contains).toList());
        return jdbc.query("SELECT r.id, t.key, " + AT + " AS at, r.title, r.status, r.data->>'number' AS number, " + AMOUNT + " AS amount, "
                + "CASE WHEN t.key = 'communication' THEN r.data->>'channel' END AS channel, "
                + "CASE WHEN t.key = 'ticket' AND coalesce(r.data->>'fromEmail', '') <> '' THEN 'in' END AS direction, "
                + "left(CASE t.key WHEN 'ticket' THEN r.data->>'description' WHEN 'visit_report' THEN r.data->>'outcome' "
                + "WHEN 'communication' THEN r.data->>'body' END, 4000) AS text, " + TimelineSql.PERSON + " AS author "
                + "FROM record r JOIN object_type t ON t.id = r.object_type_id WHERE r.id = " + TimelineQuery.ANY_ID
                + " AND r.id <> :opened AND t.key IN (:kinds)" + q.page(AT, "r.id"), params, (rs, n) -> {
            UUID id = rs.getObject("id", UUID.class);
            Map<String, Object> data = new HashMap<>();
            data.put("number", rs.getString("number"));
            data.put("amount", rs.getBigDecimal("amount"));
            return new TimelineItem(id, rs.getString("key"), TimelineQuery.instant(rs, "at"), rs.getString("direction"),
                    rs.getString("channel"), rs.getString("title"), rs.getString("text"), rs.getString("author"), null, null,
                    rs.getString("status"), q.origin(id), List.of(), data);
        });
    }
}
