package app.crm.timeline;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// gli allegati dei record. Quelli di un'attività stanno dentro la sua voce
@Component
@RequiredArgsConstructor
class FileSource implements TimelineSource {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Set<String> kinds() {
        return Set.of("file");
    }

    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        return jdbc.query("SELECT f.*, coalesce(nullif(u.name, ''), u.email, p.email) AS author FROM file_object f "
                + "LEFT JOIN users u ON u.id = f.uploaded_by LEFT JOIN portal_user p ON p.id = f.uploaded_by "
                + "WHERE f.record_id = " + TimelineQuery.ANY_ID + q.page("f.created_at", "f.id"), q.params(), (rs, n) -> {
            UUID id = rs.getObject("id", UUID.class);
            String name = rs.getString("filename");
            return new TimelineItem(id, "file", TimelineQuery.instant(rs, "created_at"), null, null, name, null,
                    rs.getString("author"), null, null, null, q.origin(rs.getObject("record_id", UUID.class)),
                    List.of(new TimelineFile(id, name, rs.getString("mime"), rs.getLong("size"))),
                    Map.of("customerVisible", rs.getBoolean("customer_visible")));
        });
    }
}
