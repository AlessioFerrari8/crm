package app.crm.timeline;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class NoteSource implements TimelineSource {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Set<String> kinds() {
        return Set.of("note");
    }

    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        return jdbc.query("SELECT n.* FROM record_note n WHERE n.record_id = " + TimelineQuery.ANY_ID
                + q.page("n.created_at", "n.id"), q.params(), (rs, n) -> {
            UUID recordId = rs.getObject("record_id", UUID.class);
            Map<String, Object> data = new HashMap<>();
            data.put("recordId", recordId);
            data.put("customerVisible", rs.getBoolean("customer_visible"));
            data.put("updatedAt", TimelineQuery.instant(rs, "updated_at"));
            data.put("mine", q.actor().id().equals(rs.getObject("author_id", UUID.class)));
            return new TimelineItem(rs.getObject("id", UUID.class), "note", TimelineQuery.instant(rs, "created_at"), null, null,
                    null, rs.getString("body"), rs.getString("author_name"), null, null, null, q.origin(recordId), List.of(), data);
        });
    }
}
