package app.crm.timeline;

import app.crm.entities.Record;
import app.crm.security.Actor;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Una pagina di cronologia chiesta alle sorgenti. related: i record collegati, solo quelli che l'attore può leggere; il
// record aperto è già stato controllato. kinds: le voci chieste
public record TimelineQuery(Actor actor, Record opened, Map<UUID, TimelineItem.Origin> related, Set<String> kinds,
                            TimelineCursor before, int limit, ZoneId zone) {

    // :ids (testo, da usare con ANY_ID), :opened, :kinds, :limit, :zone, e :beforeAt e :beforeId se c'è un cursore
    public Map<String, Object> params() {
        Map<String, Object> params = new HashMap<>();
        StringBuilder ids = new StringBuilder("{").append(opened.getId());
        related.keySet().forEach(id -> ids.append(',').append(id));
        params.put("ids", ids.append('}').toString());
        params.put("opened", opened.getId());
        params.put("kinds", kinds);
        params.put("limit", limit);
        params.put("zone", zone.getId());
        if (before != null) {
            params.put("beforeAt", before.at().atOffset(ZoneOffset.UTC));
            params.put("beforeId", before.id());
        }
        return params;
    }

    // un parametro solo invece di duemila; dentro una SELECT si legge una volta, e non a ogni riga
    public static final String ANY_ID = "ANY (CAST((SELECT CAST(:ids AS uuid[])) AS uuid[]))";

    // la coda di ogni query: le voci dopo il cursore, nell'ordine giusto e non più di una pagina
    public String page(String at, String id) {
        String after = before == null ? "" : " AND (" + at + ", " + id + ") < (:beforeAt, :beforeId)";
        return after + " ORDER BY " + at + " DESC, " + id + " DESC LIMIT :limit";
    }

    // null se è il record aperto
    public TimelineItem.Origin origin(UUID recordId) {
        return related.get(recordId);
    }

    public static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
        return at == null ? null : at.toInstant();
    }
}
