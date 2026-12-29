package app.crm.timeline;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// le attività fatte. Quelle ancora aperte sono il prossimo passo, non la storia
@Component
@RequiredArgsConstructor
class TaskSource implements TimelineSource {

    private static final String AT = "coalesce(" + TimelineSql.moment("completedAt") + ", r.updated_at, r.created_at)";

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Set<String> kinds() {
        return Set.of("task");
    }

    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        return jdbc.query("SELECT r.id, " + AT + " AS at, r.title, left(r.data->>'description', 4000) AS text, r.status, "
                + TimelineSql.PERSON + " AS author FROM record r JOIN object_type t ON t.id = r.object_type_id AND t.key = 'task' "
                + "WHERE r.id = " + TimelineQuery.ANY_ID + " AND r.id <> :opened AND NOT (" + TimelineSql.TASK_OPEN + ")" + q.page(AT, "r.id"),
                q.params(), (rs, n) -> {
            UUID id = rs.getObject("id", UUID.class);
            return new TimelineItem(id, "task", TimelineQuery.instant(rs, "at"), null, null, rs.getString("title"),
                    rs.getString("text"), rs.getString("author"), null, null, rs.getString("status"), q.origin(id), List.of(), Map.of());
        });
    }
}
