package app.crm.timeline;

import app.crm.entities.Record;
import app.crm.security.Actor;
import app.crm.services.RecordAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Quando ci si è sentiti l'ultima volta e che cosa viene dopo, sul record e su quelli che lo riguardano
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SummaryService {

    // Contatti e passi dei record in about(root, id), ognuno con il suo root. Li usa anche "Da ricontattare", che così non dice il
    // contrario della scheda. Vogliono :now. Un'email in coda o non partita non è ancora un contatto
    static final String ACTIVITIES = "SELECT a.root, c.occurred_at AS at, c.kind, c.direction, c.author_name AS author FROM about a "
            + "JOIN activity_link l ON l.record_id = a.id JOIN activity c ON c.id = l.activity_id "
            + "WHERE c.is_deleted = false AND c.status IN ('done', 'sent') UNION ALL ";
    static final String REQUESTS = "SELECT a.root, coalesce(" + TimelineSql.moment("receivedAt") + ", r.created_at), 'ticket', 'in', r.data->>'fromEmail' "
            + "FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'ticket' "
            + "WHERE coalesce(r.data->>'fromEmail', '') <> '' "
            + "UNION ALL SELECT a.root, coalesce(" + TimelineSql.moment("date") + ", r.created_at), 'communication', NULL, " + TimelineSql.PERSON
            + " FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'communication'";

    // un promemoria nato da un'attività la ripete: vale l'attività
    static final String STEPS = "SELECT a.root, r.id, 'task' AS kind, r.title, r.data->>'dueDate' AS at, " + TimelineSql.moment("dueDate") + " AS due, "
            + "r.created_at FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'task' "
            + "WHERE " + TimelineSql.TASK_OPEN
            + " UNION ALL SELECT a.root, r.id, 'reminder', r.title, r.data->>'dueAt', " + TimelineSql.moment("dueAt") + ", r.created_at "
            + "FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'reminder' "
            + "WHERE coalesce(r.data->>'done', '') <> 'true' AND coalesce(r.data->>'sourceObject', '') <> 'task' "
            + "UNION ALL SELECT a.root, r.id, 'event', r.title, r.data->>'start', " + TimelineSql.moment("start") + ", r.created_at "
            + "FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id AND t.key = 'calendar_event' "
            + "WHERE " + TimelineSql.moment("start") + " > :now";

    private final NamedParameterJdbcTemplate jdbc;
    private final RecordAccessService recordAccess;
    private final RecordRelations relations;
    private final ActivityAccessService access;

    @Value("${app.timezone:Europe/Rome}")
    private String timezone;

    public TimelineSummary summary(Actor actor, UUID recordId) {
        Record opened = recordAccess.assertReadable(actor, recordId);
        String type = opened.getObjectType().getKey();
        Map<String, Object> params = new HashMap<>(Map.of("opened", recordId, "openedType", type, "zone", timezone,
                "now", OffsetDateTime.now()));
        String about = "WITH root AS (SELECT CAST(:opened AS uuid) AS id, CAST(:openedType AS text) AS key), "
                + relations.aboutSql(actor, Set.of(type), params);
        String contacts = (access.canReadAny(actor) ? ACTIVITIES : "") + REQUESTS;
        TimelineSummary.LastContact last = jdbc.query(about + " SELECT * FROM (" + contacts + ") c(root, at, kind, direction, author) "
                + "WHERE c.at <= :now + interval '5 minutes' ORDER BY c.at DESC LIMIT 1", params, rs -> rs.next()
                ? new TimelineSummary.LastContact(TimelineQuery.instant(rs, "at"), rs.getString("kind"), rs.getString("direction"), rs.getString("author"))
                : null);
        // la più vicina, anche già scaduta; senza data, o con una data scritta male, per ultima. Un'attività non è il passo di sé stessa
        TimelineSummary.NextStep next = jdbc.query(about + " SELECT s.id, s.kind, s.title, CASE WHEN s.due IS NOT NULL THEN s.at END AS at FROM (" + STEPS + ") s "
                + "WHERE s.id <> s.root ORDER BY s.due NULLS LAST, s.created_at, s.id LIMIT 1",
                params, rs -> rs.next()
                ? new TimelineSummary.NextStep(rs.getString("at"), rs.getString("kind"), rs.getString("title"), rs.getObject("id", UUID.class))
                : null);
        return new TimelineSummary(last, next);
    }
}
