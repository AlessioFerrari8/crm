package app.crm.timeline;

import app.crm.dtos.HistoryEntry;
import app.crm.entities.AuditLog;
import app.crm.repositories.AuditLogRepository;
import app.crm.services.RecordHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// Il registro delle modifiche, raccolto: quelle della stessa persona allo stesso record nella stessa ora sono una voce sola,
// alla data dell'ultima, con il valore di prima e quello finale di ogni campo
@Component
@RequiredArgsConstructor
class ChangeSource implements TimelineSource {

    private static final int MAX_FOLDED = 100;
    private static final String HOUR = "date_trunc('hour', l.created_at, 'UTC')";
    private static final String SAME_GROUP = "o.resource_id = l.resource_id AND o.action = l.action AND o.actor_id IS NOT DISTINCT FROM l.actor_id";

    private final NamedParameterJdbcTemplate jdbc;
    private final AuditLogRepository audit;
    private final RecordHistoryService history;

    @Override
    public Set<String> kinds() {
        return Set.of(TimelineService.CHANGE);
    }

    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        // record per record, così ognuno legge dall'indice solo le sue ultime righe: diff è pesante e il registro è lungo.
        // La voce è l'ultima riga del gruppo, che resta la stessa in qualunque pagina
        List<UUID> last = jdbc.query("SELECT g.id FROM unnest(CAST(:ids AS text[])) i(record_id) CROSS JOIN LATERAL ("
                + "SELECT l.id, l.created_at FROM audit_log l WHERE l.resource_id = i.record_id AND NOT EXISTS (SELECT 1 FROM audit_log o WHERE "
                + SAME_GROUP + " AND o.created_at >= l.created_at AND o.created_at < " + HOUR + " + interval '1 hour' "
                + "AND (o.created_at, o.id) > (l.created_at, l.id))" + q.page("l.created_at", "l.id") + ") g "
                + "ORDER BY g.created_at DESC, g.id DESC LIMIT :limit", q.params(), (rs, n) -> rs.getObject("id", UUID.class));
        if (last.isEmpty()) return List.of();

        // dalla più recente
        Map<UUID, List<UUID>> groups = new LinkedHashMap<>();
        last.forEach(id -> groups.put(id, new ArrayList<>()));
        jdbc.query("SELECT l.id AS last, f.id FROM audit_log l CROSS JOIN LATERAL (SELECT o.id, o.created_at FROM audit_log o WHERE "
                + SAME_GROUP + " AND o.created_at >= " + HOUR + " AND (o.created_at, o.id) <= (l.created_at, l.id) "
                + "ORDER BY o.created_at DESC, o.id DESC LIMIT " + MAX_FOLDED + ") f WHERE l.id IN (:last) ORDER BY f.created_at DESC, f.id DESC",
                Map.of("last", last), rs -> {
                    groups.get(rs.getObject("last", UUID.class)).add(rs.getObject("id", UUID.class));
                });

        List<AuditLog> logs = audit.findAllById(groups.values().stream().flatMap(List::stream).toList());
        List<HistoryEntry> entries = history.describe(q.actor(), logs);
        Map<UUID, HistoryEntry> byId = new HashMap<>();
        for (int i = 0; i < logs.size(); i++) byId.put(logs.get(i).getId(), entries.get(i));
        Map<UUID, UUID> records = logs.stream().collect(Collectors.toMap(AuditLog::getId, l -> UUID.fromString(l.getResourceId())));

        List<TimelineItem> items = new ArrayList<>();
        groups.forEach((id, rows) -> {
            HistoryEntry entry = byId.get(id);
            Map<String, Object> data = new HashMap<>();
            data.put("changes", fold(rows.stream().map(byId::get).toList()));
            data.put("count", rows.size());
            items.add(new TimelineItem(id, TimelineService.CHANGE, entry.at(), null, null, entry.action(), null, entry.author(), null,
                    null, null, q.origin(records.get(id)), List.of(), data));
        });
        return items;
    }

    // un campo cambiato e poi rimesso com'era non è cambiato
    private static List<HistoryEntry.Change> fold(List<HistoryEntry> newestFirst) {
        Map<String, HistoryEntry.Change> fields = new LinkedHashMap<>();
        newestFirst.forEach(entry -> entry.changes().forEach(change -> fields.merge(change.field(), change,
                (newer, older) -> new HistoryEntry.Change(newer.field(), older.from(), newer.to()))));
        return fields.values().stream().filter(c -> !c.from().equals(c.to())).toList();
    }
}
