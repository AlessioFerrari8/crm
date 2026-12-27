package app.crm.services;

import app.crm.dtos.QueryRecordsDto;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Esegue contro Postgres, via EntityManager, le query compilate da RecordFilterCompiler (la
// parte pura/testabile è lì). Qui restano solo l'assemblaggio delle condizioni su colonne native
// (status/q/scope) e l'esecuzione native query con binding parametrico.
@Service
@RequiredArgsConstructor
public class RecordQueryService {

    private final RecordFilterCompiler filterCompiler;

    @PersistenceContext
    private EntityManager entityManager;

    public record QueryResult(List<Record> items, long total, int page, int pageSize) {
    }

    public record DuplicatePair(UUID leftId, UUID rightId, double score) {
    }

    // me: chi sta guardando, per i filtri che lo nominano
    public QueryResult query(ObjectType obj, QueryRecordsDto q, ScopeFilter scope, UUID me) {
        int page = (q.getPage() != null && q.getPage() > 0) ? q.getPage() : 1;
        int pageSize = (q.getPageSize() != null) ? Math.clamp(q.getPageSize(), 1, 200) : 50;

        StringBuilder where = new StringBuilder("object_type_id = ? AND is_deleted = false");
        List<Object> params = new ArrayList<>();
        params.add(obj.getId());

        if (q.getStatus() != null && !q.getStatus().isBlank()) {
            where.append(" AND status = ?");
            params.add(q.getStatus());
        }
        if (q.getQ() != null && !q.getQ().isBlank()) {
            where.append(" AND title ILIKE ? ESCAPE '\\'");
            params.add("%" + escapeLike(q.getQ()) + "%");
        }
        where.append(" AND ").append(scope.toSql("record", params));
        String advanced = filterCompiler.compileWhere(q.getFilter(), obj, me, params);
        if (advanced != null && !advanced.isBlank()) {
            where.append(" AND ").append(advanced);
        }

        String orderBy = filterCompiler.compileOrderBy(q.getSort(), obj);
        String whereClause = where.toString();

        String selectSql = "SELECT * FROM record WHERE " + whereClause + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?";
        List<Object> selectParams = new ArrayList<>(params);
        selectParams.add(pageSize);
        selectParams.add((long) (page - 1) * pageSize);

        List<Record> items = records(selectSql, selectParams);

        String countSql = "SELECT COUNT(*) FROM record WHERE " + whereClause;
        Query countQuery = entityManager.createNativeQuery(countSql);
        bindParams(countQuery, params);
        long total = ((Number) countQuery.getSingleResult()).longValue();

        return new QueryResult(items, total, page, pageSize);
    }

    // cestino: gli ultimi eliminati del tipo
    public List<Record> trash(UUID objectTypeId, ScopeFilter scope) {
        List<Object> params = new ArrayList<>(List.of(objectTypeId));
        return records("SELECT r.* FROM record r WHERE r.object_type_id = ? AND r.is_deleted = true AND " + scope.toSql("r", params)
                + " ORDER BY r.updated_at DESC LIMIT 50", params);
    }

    // full-text sui valori del jsonb più il titolo, già filtrata per permessi: per ogni regola di visibilità, i tipi a cui si
    // applica. La stessa espressione dell'indice idx_record_data_fts (IndexRunner), o l'indice non viene usato
    public List<Record> search(String text, Map<ScopeFilter, List<UUID>> types) {
        List<Object> params = new ArrayList<>();
        List<String> visible = new ArrayList<>();
        types.forEach((scope, ids) -> {
            params.addAll(ids);
            visible.add("(r.object_type_id IN (" + String.join(", ", Collections.nCopies(ids.size(), "?")) + ") AND "
                    + scope.toSql("r", params) + ")");
        });
        params.addAll(List.of(text, text, text));
        return records("SELECT r.* FROM record r WHERE r.is_deleted = false AND (" + String.join(" OR ", visible) + ") "
                + "AND (to_tsvector('italian', r.data) @@ plainto_tsquery('italian', ?) OR r.title ILIKE concat('%', ?, '%')) "
                + "ORDER BY ts_rank(to_tsvector('italian', r.data), plainto_tsquery('italian', ?)) DESC, r.updated_at DESC "
                + "LIMIT 30", params);
    }

    // coppie di record dello stesso tipo con titoli simili. similarity() è di pg_trgm; 0.6 è una soglia prudente (0.3 troppo,
    // 0.8 quasi niente). r1.id < r2.id evita di restituire la stessa coppia due volte a specchio. % è lo stesso confronto
    // fermo a 0.3, ma passa dall'indice trigram: senza, ogni titolo si confronta con tutti gli altri
    public List<DuplicatePair> duplicates(UUID objectTypeId, double threshold, ScopeFilter scope) {
        List<Object> params = new ArrayList<>(List.of(objectTypeId));
        // lo scope sta qui perché dopo il limit taglierebbe le coppie giuste
        String visible = scope.toSql("r1", params) + " AND " + scope.toSql("r2", params);
        params.add(threshold);
        Query query = entityManager.createNativeQuery("SELECT r1.id, r2.id, similarity(r1.title, r2.title) AS score "
                + "FROM record r1 JOIN record r2 ON r1.object_type_id = r2.object_type_id AND r1.id < r2.id "
                + "WHERE r1.object_type_id = ? AND r1.is_deleted = false AND r2.is_deleted = false AND " + visible
                + " AND r1.title % r2.title AND similarity(r1.title, r2.title) > ? ORDER BY score DESC LIMIT 200");
        bindParams(query, params);
        query.setHint("jakarta.persistence.query.timeout", 10_000);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows.stream().map(r -> new DuplicatePair((UUID) r[0], (UUID) r[1], ((Number) r[2]).doubleValue())).toList();
    }

    @SuppressWarnings("unchecked")
    private List<Record> records(String sql, List<Object> params) {
        Query query = entityManager.createNativeQuery(sql, Record.class);
        bindParams(query, params);
        return query.getResultList();
    }

    // esiste un altro record (non cancellato) dello stesso tipo con lo stesso valore per il
    // campo? Enforcement di FieldDef.isUnique (RecordWriter). Confronto testuale su data->>key:
    // esatto per i tipi su cui "unico" ha senso (TEXT/EMAIL/VARCHAR/PHONE/...); anche la chiave
    // viaggia come parametro JDBC, zero testo non validato nella SQL.
    public boolean hasDuplicateValue(UUID objectTypeId, String fieldKey, String value, UUID excludeId) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM record WHERE object_type_id = ? AND is_deleted = false AND data->>? = ?");
        List<Object> params = new ArrayList<>(List.of(objectTypeId, fieldKey, value));
        if (excludeId != null) {
            sql.append(" AND id <> ?");
            params.add(excludeId);
        }
        Query query = entityManager.createNativeQuery(sql.toString());
        bindParams(query, params);
        return ((Number) query.getSingleResult()).longValue() > 0;
    }

    // primo record (non cancellato) del tipo con quel valore testuale per il campo: usato dalle
    // integrazioni per l'upsert via ID esterno (es. Cal.com booking uid -> calendar_event.externalId)
    public Optional<UUID> findIdByFieldValue(UUID objectTypeId, String fieldKey, String value) {
        Query query = entityManager.createNativeQuery(
                "SELECT CAST(id AS text) FROM record WHERE object_type_id = ? AND is_deleted = false AND data->>? = ? LIMIT 1");
        bindParams(query, List.of(objectTypeId, fieldKey, value));
        @SuppressWarnings("unchecked")
        List<String> ids = query.getResultList();
        return ids.isEmpty() ? Optional.empty() : Optional.of(UUID.fromString(ids.get(0)));
    }

    private void bindParams(Query query, List<Object> params) {
        for (int i = 0; i < params.size(); i++) {
            query.setParameter(i + 1, params.get(i));
        }
    }

    private String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
