package app.crm.timeline;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Gli eventi del calendario, all'ora in cui cominciano: status planned finché non sono finiti, poi ended. Quando c'è l'esito
// resta solo quello (ActivitySource), con lo stesso eventId
@Component
@RequiredArgsConstructor
class EventSource implements TimelineSource {

    private static final String AT = "coalesce(" + TimelineSql.moment("start") + ", r.created_at)";

    private final NamedParameterJdbcTemplate jdbc;
    private final ActivityAccessService access;

    @Override
    public Set<String> kinds() {
        return Set.of("event");
    }

    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        // chi non può leggere le attività non vedrebbe né l'esito né l'evento
        String open = !access.canReadAny(q.actor()) ? ""
                : " AND NOT EXISTS (SELECT 1 FROM activity a WHERE a.event_id = r.id AND a.is_deleted = false)";
        return jdbc.query("SELECT r.id, " + AT + " AS at, r.title, left(r.data->>'description', 4000) AS text, r.data->>'location' AS location, "
                + "r.data->>'end' AS ends, coalesce(r.data->>'allDay', '') = 'true' AS all_day, "
                + "round(extract(epoch FROM " + TimelineSql.moment("end") + " - " + TimelineSql.moment("start") + ") / 60) AS minutes, "
                + "CASE WHEN " + TimelineSql.EVENT_END + " < now() THEN 'ended' ELSE 'planned' END AS state, "
                + TimelineSql.PERSON + " AS author FROM record r JOIN object_type t ON t.id = r.object_type_id AND t.key = 'calendar_event' "
                + "WHERE r.id = " + TimelineQuery.ANY_ID + " AND r.id <> :opened" + open + q.page(AT, "r.id"), q.params(), (rs, n) -> {
            UUID id = rs.getObject("id", UUID.class);
            boolean allDay = rs.getBoolean("all_day");
            int minutes = rs.getInt("minutes");
            Map<String, Object> data = new HashMap<>();
            data.put("eventId", id);
            data.put("allDay", allDay);
            data.put("end", rs.getString("ends"));
            data.put("location", rs.getString("location"));
            return new TimelineItem(id, "event", TimelineQuery.instant(rs, "at"), null, null, rs.getString("title"),
                    rs.getString("text"), rs.getString("author"), null, allDay || minutes <= 0 ? null : minutes,
                    rs.getString("state"), q.origin(id), List.of(), data);
        });
    }
}
