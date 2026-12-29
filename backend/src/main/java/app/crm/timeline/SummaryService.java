package app.crm.timeline;

import app.crm.entities.Record;
import app.crm.security.Actor;
import app.crm.services.RecordAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Quando ci si è sentiti l'ultima volta e che cosa viene dopo, sul record e su quelli che lo riguardano
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SummaryService {

    // un'email in coda o non partita non è ancora un contatto
    private static final String ACTIVITIES = "SELECT c.occurred_at AS at, c.kind, c.direction, c.author_name AS author FROM about a "
            + "JOIN activity_link l ON l.record_id = a.id JOIN activity c ON c.id = l.activity_id "
            + "WHERE c.is_deleted = false AND c.status IN ('done', 'sent') UNION ALL ";
    private static final String REQUESTS = "SELECT coalesce(" + TimelineSql.moment("receivedAt") + ", r.created_at), 'ticket', 'in', r.data->>'fromEmail' "
            + "FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'ticket' "
            + "WHERE coalesce(r.data->>'fromEmail', '') <> '' "
            + "UNION ALL SELECT coalesce(" + TimelineSql.moment("date") + ", r.created_at), 'communication', NULL, " + TimelineSql.PERSON
            + " FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'communication'";

    // un promemoria nato da un'attività la ripete: vale l'attività
    private static final String STEPS = "SELECT r.id, 'task' AS kind, r.title, r.data->>'dueDate' AS at, " + TimelineSql.moment("dueDate") + " AS due, "
            + "r.created_at FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'task' "
            + "WHERE r.id <> :opened AND " + TimelineSql.TASK_OPEN
            + " UNION ALL SELECT r.id, 'reminder', r.title, r.data->>'dueAt', " + TimelineSql.moment("dueAt") + ", r.created_at "
            + "FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'reminder' "
            + "WHERE r.id <> :opened AND coalesce(r.data->>'done', '') <> 'true' AND coalesce(r.data->>'sourceObject', '') <> 'task' "
            + "UNION ALL SELECT r.id, 'event', r.title, r.data->>'start', " + TimelineSql.moment("start") + ", r.created_at "
            + "FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'calendar_event' "
            + "WHERE r.id <> :opened AND " + TimelineSql.moment("start") + " > now()";

    private final NamedParameterJdbcTemplate jdbc;
    private final RecordAccessService recordAccess;
    private final RecordRelations relations;
    private final ActivityAccessService access;

    @Value("${app.timezone:Europe/Rome}")
    private String timezone;

    public TimelineSummary summary(Actor actor, UUID recordId) {
        Record opened = recordAccess.assertReadable(actor, recordId);
        String type = opened.getObjectType().getKey();
        Map<String, Object> params = new HashMap<>(Map.of("opened", recordId, "openedType", type, "zone", timezone));
        String about = "WITH root AS (SELECT CAST(:opened AS uuid) AS id, CAST(:openedType AS text) AS key), "
                + relations.aboutSql(actor, Set.of(type), params);
        String contacts = (access.canReadAny(actor) ? ACTIVITIES : "") + REQUESTS;
        TimelineSummary.LastContact last = jdbc.query(about + " SELECT * FROM (" + contacts + ") c(at, kind, direction, author) "
                + "WHERE c.at <= now() + interval '5 minutes' ORDER BY c.at DESC LIMIT 1", params, rs -> rs.next()
                ? new TimelineSummary.LastContact(TimelineQuery.instant(rs, "at"), rs.getString("kind"), rs.getString("direction"), rs.getString("author"))
                : null);
        // la più vicina, anche già scaduta; senza data, o con una data scritta male, per ultima
        TimelineSummary.NextStep next = jdbc.query(about + " SELECT s.id, s.kind, s.title, CASE WHEN s.due IS NOT NULL THEN s.at END AS at FROM (" + STEPS + ") s ORDER BY s.due NULLS LAST, s.created_at, s.id LIMIT 1",
                params, rs -> rs.next()
                ? new TimelineSummary.NextStep(rs.getString("at"), rs.getString("kind"), rs.getString("title"), rs.getObject("id", UUID.class))
                : null);
        return new TimelineSummary(last, next);
    }
}
