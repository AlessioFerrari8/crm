package app.crm.timeline;

import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.Record;
import app.crm.security.Actor;
import app.crm.services.RecordAccessService;
import app.crm.services.ScopeFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Chi sta intorno a un record: il suo cliente e i record che lo citano
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecordRelations {

    private static final int MAX_RELATED = 2000;

    // il tipo a cui punta il campo relazione f, vuoto se accetta tutto
    static final String TARGET = "coalesce(f.config->>'targetObject', '')";
    private static final String REL = "rel AS MATERIALIZED (SELECT f.object_type_id AS type_id, f.key AS field, " + TARGET + " AS target "
            + "FROM field_def f WHERE f.type = 'RELATION' AND f.object_type_id IN (:relTypes) AND " + TARGET + " IN ('', :relTargets)), ";

    private final NamedParameterJdbcTemplate jdbc;
    private final RecordAccessService recordAccess;

    public record Related(UUID id, String objectKey, String title) {
    }

    // company e contact possono mancare. Sono gli id scritti nel record: i permessi li guarda chi li usa
    public record Party(UUID company, UUID contact) {
    }

    public Party partyOf(Record record) {
        String type = record.getObjectType().getKey();
        return new Party("company".equals(type) ? record.getId() : target(record, "company"),
                "contact".equals(type) ? record.getId() : target(record, "contact"));
    }

    // per un'azienda i suoi contatti e chi cita lei o uno di loro, per gli altri record chi li cita. Un passo solo, i 2000 più
    // recenti, e solo quelli che l'attore può leggere
    public List<UUID> relatedIds(Actor actor, Record record) {
        return related(actor, record).stream().map(Related::id).toList();
    }

    public List<Related> related(Actor actor, Record record) {
        String type = record.getObjectType().getKey();
        Map<String, Object> params = new HashMap<>(Map.of("opened", record.getId(), "openedType", type, "max", MAX_RELATED));
        return jdbc.query("WITH root AS (SELECT CAST(:opened AS uuid) AS id, CAST(:openedType AS text) AS key), "
                        + aboutSql(actor, Set.of(type), params)
                        + " SELECT r.id, t.key, r.title FROM about a JOIN record r ON r.id = a.id JOIN object_type t ON t.id = r.object_type_id "
                        + "WHERE r.id <> :opened ORDER BY r.created_at DESC, r.id DESC LIMIT :max",
                params, (rs, n) -> new Related(rs.getObject("id", UUID.class), rs.getString("key"), rs.getString("title")));
    }

    // Le CTE che da root(id, key) portano ad about(root, id): ogni record di partenza con sé stesso e con quelli che lo
    // riguardano, già filtrati per permesso e "solo i propri". Si legge il jsonb e non record_link: i record importati o
    // vecchi possono non avere il collegamento. rootTypes: i tipi che root può contenere
    String aboutSql(Actor actor, Set<String> rootTypes, Map<String, Object> params) {
        Readable readable = readable(actor, rootTypes.contains("company") ? union(rootTypes, "contact") : rootTypes, params);
        if (readable.records().isEmpty()) return "about AS (SELECT r.id AS root, r.id FROM root r)";

        String members = "SELECT r.id AS root, r.id, r.key FROM root r";
        if (rootTypes.contains("company") && readable.contacts() != null) {
            members += " UNION ALL SELECT r.id, c.id, 'contact' FROM root r JOIN record c ON " + cites("c", "'company'", "r.id")
                    + " JOIN object_type ct ON ct.id = c.object_type_id AND ct.key = 'contact' WHERE r.key = 'company' "
                    + "AND c.is_deleted = false AND " + readable.contacts();
        }
        return REL + "member AS (" + members + "), "
                + "about AS (SELECT root, id FROM member UNION SELECT m.root, x.id FROM member m "
                + "JOIN (SELECT DISTINCT field, target FROM rel) f ON f.target IN ('', m.key) "
                + "JOIN record x ON " + cites("x", "f.field", "m.id")
                + " JOIN rel ON rel.type_id = x.object_type_id AND rel.field = f.field AND rel.target = f.target "
                + "WHERE x.is_deleted = false AND (" + readable.records() + "))";
    }

    // Il cammino inverso, per chi guarda tutti i clienti insieme: partire dai pochi record che contano costa molto meno che cercare
    // quelli di ognuno. Qui about(root, id) è ogni record leggibile con sé stesso, touchedSql ne sceglie alcuni, e customers(id)
    // sono i clienti per cui aboutSql li avrebbe trovati
    String customersSql(Actor actor, String touchedSql, Map<String, Object> params) {
        Readable readable = readable(actor, Set.of("company", "contact"), params);
        String companies = readable.contacts() == null ? "" : " UNION SELECT CAST(v.id AS uuid) FROM cited JOIN record c ON c.id = cited.id "
                + "JOIN object_type ct ON ct.id = c.object_type_id AND ct.key = 'contact' " + idsIn("c.data->'company'")
                + " AND c.is_deleted = false AND " + readable.contacts();
        return REL + "about AS NOT MATERIALIZED (SELECT x.id AS root, x.id FROM record x WHERE x.is_deleted = false AND (" + readable.records() + ")), "
                + "touched AS MATERIALIZED (SELECT x.id, x.object_type_id, x.data FROM record x WHERE x.id IN (" + touchedSql + ")), "
                + "cited AS (SELECT id FROM touched UNION SELECT CAST(v.id AS uuid) FROM touched x JOIN rel ON rel.type_id = x.object_type_id "
                + idsIn("x.data->rel.field") + "), customers AS (SELECT id FROM cited" + companies + ")";
    }

    // le condizioni su un record x, vuota se non si può leggere niente, e su un contatto c, null se non si possono leggere
    private record Readable(String records, String contacts) {
    }

    // fra i record di questi tipi e quelli che li possono citare
    private Readable readable(Actor actor, Set<String> targets, Map<String, Object> params) {
        params.put("relTargets", targets);
        Map<ScopeFilter, List<UUID>> readable = new LinkedHashMap<>();
        List<UUID> types = new ArrayList<>();
        String[] contacts = new String[1];
        jdbc.query("SELECT DISTINCT t.id, t.key FROM object_type t LEFT JOIN field_def f ON f.object_type_id = t.id AND f.type = 'RELATION' "
                + "AND " + TARGET + " IN ('', :relTargets) WHERE f.id IS NOT NULL OR t.key IN (:relTargets) ORDER BY t.key", params, rs -> {
            String key = rs.getString("key");
            UUID id = rs.getObject("id", UUID.class);
            recordAccess.readScope(actor, key).map(scope -> recordAccess.scopeFilter(actor, scope, key)).ifPresent(filter -> {
                readable.computeIfAbsent(filter, f -> new ArrayList<>()).add(id);
                types.add(id);
                if ("contact".equals(key)) contacts[0] = filter.toSql("c", "relMe");
            });
        });
        params.put("relTypes", types);
        params.put("relMe", actor.id());
        List<String> allowed = new ArrayList<>();
        readable.forEach((filter, ids) -> {
            String name = "relTypes" + allowed.size();
            params.put(name, ids);
            allowed.add("(x.object_type_id IN (:" + name + ") AND " + filter.toSql("x", "relMe") + ")");
        });
        return new Readable(String.join(" OR ", allowed), contacts[0]);
    }

    // gli id validi scritti in un campo relazione, uno solo o una lista
    private static String idsIn(String value) {
        return "CROSS JOIN LATERAL jsonb_array_elements_text(CASE jsonb_typeof(" + value + ") WHEN 'array' THEN " + value
                + " ELSE jsonb_build_array(" + value + ") END) AS v(id) WHERE pg_input_is_valid(v.id, 'uuid')";
    }

    // il campo vale quell'id, o lo ha nella sua lista. Così scritto usa l'indice GIN su data
    static String cites(String alias, String field, String id) {
        return "(" + alias + ".data @> jsonb_build_object(" + field + ", CAST(" + id + " AS text)) OR "
                + alias + ".data @> jsonb_build_object(" + field + ", jsonb_build_array(CAST(" + id + " AS text))))";
    }

    private static Set<String> union(Set<String> types, String other) {
        Set<String> all = new HashSet<>(types);
        all.add(other);
        return all;
    }

    // il campo che si chiama come il tipo a cui punta, altrimenti il primo che ci punta
    private static UUID target(Record record, String type) {
        List<FieldDef> fields = record.getObjectType().getFields().stream()
                .filter(f -> f.getType() == FieldType.RELATION && f.getConfig() != null
                        && type.equals(f.getConfig().get("targetObject")))
                .sorted((a, b) -> Boolean.compare(type.equals(b.getKey()), type.equals(a.getKey()))).toList();
        for (FieldDef field : fields) {
            Object value = record.getData() == null ? null : record.getData().get(field.getKey());
            if (value instanceof List<?> many) value = many.isEmpty() ? null : many.getFirst();
            UUID id = uuid(value);
            if (id != null) return id;
        }
        return null;
    }

    static UUID uuid(Object value) {
        try {
            return value == null ? null : UUID.fromString(value.toString());
        } catch (IllegalArgumentException e) {
            return null; // un vecchio valore scritto a mano
        }
    }
}
