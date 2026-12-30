package app.crm.timeline;

import app.crm.services.RecordAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

@Component
@RequiredArgsConstructor
class ActivitySource implements TimelineSource {

    // oltre, il testo intero lo dà GET /api/activities/{id}
    private static final int PREVIEW = 4000;

    private final NamedParameterJdbcTemplate jdbc;
    private final ActivityAccessService access;
    private final RecordAccessService recordAccess;

    @Override
    public Set<String> kinds() {
        return ActivityService.KINDS.keySet();
    }

    // un'attività collegata a più record dell'elenco compare una volta: come sua se c'è il record aperto, altrimenti dal principale
    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        if (!access.canReadAny(q.actor())) return List.of();
        Predicate<UUID> editable = access.editableBy(q.actor());
        Map<String, Object> params = q.params();
        params.put("me", q.actor().id());
        // l'id dell'evento solo a chi lo può aprire
        String event = recordAccess.readScope(q.actor(), "calendar_event").map(scope -> recordAccess.scopeFilter(q.actor(), scope, "calendar_event"))
                .map(filter -> "(SELECT r.id FROM record r WHERE r.id = a.event_id AND r.is_deleted = false AND " + filter.toSql("r", "me") + ")")
                .orElse("CAST(NULL AS uuid)");
        Map<UUID, List<TimelineFile>> files = new HashMap<>();
        List<TimelineItem> items = jdbc.query("SELECT a.*, " + event + " AS event, left(a.body_text, " + PREVIEW + ") AS preview, "
                + "length(a.body_text) > " + PREVIEW + " AS cut, (SELECT l.record_id FROM activity_link l WHERE l.activity_id = a.id "
                + "AND l.record_id = " + TimelineQuery.ANY_ID + " ORDER BY l.record_id = :opened DESC, l.role = 'main' DESC, l.record_id LIMIT 1) AS via "
                + "FROM activity a WHERE a.is_deleted = false AND a.kind IN (:kinds) AND a.id IN (SELECT l.activity_id FROM activity_link l "
                + "WHERE l.record_id = " + TimelineQuery.ANY_ID + ")" + q.page("a.occurred_at", "a.id"), params, (rs, n) -> {
            UUID id = rs.getObject("id", UUID.class);
            Map<String, Object> data = new HashMap<>();
            data.put("source", rs.getString("source"));
            data.put("eventId", rs.getObject("event", UUID.class));
            data.put("truncated", rs.getBoolean("cut"));
            data.put("canEdit", editable.test(rs.getObject("author_id", UUID.class)));
            return new TimelineItem(id, rs.getString("kind"), TimelineQuery.instant(rs, "occurred_at"), rs.getString("direction"),
                    rs.getString("channel"), rs.getString("subject"), rs.getString("preview"), rs.getString("author_name"),
                    rs.getString("outcome"), rs.getObject("duration_min", Integer.class), rs.getString("status"),
                    q.origin(rs.getObject("via", UUID.class)), files.computeIfAbsent(id, i -> new ArrayList<>()), data);
        });
        if (!items.isEmpty()) {
            jdbc.query("SELECT id, activity_id, filename, mime, size FROM file_object WHERE activity_id IN (:ids) ORDER BY created_at, id",
                    Map.of("ids", files.keySet()), rs -> {
                        files.get(rs.getObject("activity_id", UUID.class)).add(new TimelineFile(rs.getObject("id", UUID.class),
                                rs.getString("filename"), rs.getString("mime"), rs.getLong("size")));
                    });
        }
        return items;
    }
}
