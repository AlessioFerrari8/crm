package app.crm.timeline;

import app.crm.entities.PermScope;
import app.crm.modules.ModuleService;
import app.crm.security.PermAction;
import app.crm.services.RbacService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// le ore registrate, con le regole di TimeService: serve il permesso sulle ore, e con "solo i propri" si vedono solo le sue
@Component
@RequiredArgsConstructor
class TimeSource implements TimelineSource {

    private final NamedParameterJdbcTemplate jdbc;
    private final RbacService rbac;
    private final ModuleService modules;

    @Override
    public Set<String> kinds() {
        return Set.of("time");
    }

    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        RbacService.Resolution reading = rbac.resolve(q.actor().roleIds(), "time", PermAction.READ);
        if (!reading.allowed() || !modules.isEnabled("projects")) return List.of();
        Map<String, Object> params = q.params();
        params.put("me", q.actor().id());
        String mine = reading.scope() == PermScope.OWN ? " AND e.user_id = :me" : "";
        return jdbc.query("SELECT e.*, coalesce(nullif(u.name, ''), u.email) AS author FROM time_entry e LEFT JOIN users u ON u.id = e.user_id "
                + "WHERE e.ended_at IS NOT NULL AND e.record_id = " + TimelineQuery.ANY_ID + mine + q.page("e.started_at", "e.id"), params,
                (rs, n) -> new TimelineItem(rs.getObject("id", UUID.class), "time", TimelineQuery.instant(rs, "started_at"), null, null,
                        null, rs.getString("description"), rs.getString("author"), null, rs.getInt("minutes"), null,
                        q.origin(rs.getObject("record_id", UUID.class)), List.of(), Map.of("billable", rs.getBoolean("billable"))));
    }
}
