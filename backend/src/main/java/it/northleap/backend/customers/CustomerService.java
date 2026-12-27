package it.northleap.backend.customers;

import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.security.Actor;
import it.northleap.backend.services.today.TodayScope;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// I "clienti": le aziende e i privati, cioè i contatti senza azienda. Permesso e scope OWN valgono su ogni metà
@Service
@RequiredArgsConstructor
public class CustomerService {

    private static final int MAX_LIMIT = 100;

    // senza azienda vuol dire anche che l'azienda è stata eliminata: altrimenti la persona sparirebbe con lei
    private static final String NO_COMPANY = "coalesce(r.data->>'company', '') NOT IN ("
            + "SELECT CAST(c.id AS text) FROM record c JOIN object_type o ON o.id = c.object_type_id "
            + "WHERE o.key = 'company' AND c.is_deleted = false)";

    private final NamedParameterJdbcTemplate jdbc;
    private final TodayScope scope;

    private record Row(CustomerPage.Item item, String sortKey) {
    }

    public CustomerPage list(Actor actor, String q, String kind, String cursor, int limit) {
        if (!List.of("all", "company", "private").contains(kind)) {
            throw new BadRequestException("Tipo di cliente non valido");
        }
        CustomerCursor after = cursor == null || cursor.isEmpty() ? null : CustomerCursor.decode(cursor);
        int size = Math.clamp(limit, 1, MAX_LIMIT);
        Map<String, Object> params = new HashMap<>();
        params.put("limit", size + 1);
        String search = clean(q);

        List<String> halves = new ArrayList<>();
        if (!kind.equals("private")) {
            scope.read(actor, "company").ifPresent(type -> halves.add(half(type, "TRUE", search, params)));
        }
        if (!kind.equals("company")) {
            scope.read(actor, "contact").ifPresent(type -> halves.add(half(type, NO_COMPANY, search, params)));
        }
        if (halves.isEmpty()) {
            return new CustomerPage(List.of(), null, 0);
        }
        if (!search.isEmpty()) {
            params.put("q", search);
        }
        String where = "TRUE";
        if (after != null) {
            where = "(sort_key, id) > (:afterTitle, :afterId)";
            params.put("afterTitle", after.title());
            params.put("afterId", after.id());
        }
        // il LEFT JOIN tiene il totale anche quando la pagina è vuota
        String sql = "WITH found AS (" + String.join(" UNION ALL ", halves) + ") "
                + "SELECT t.total, p.* FROM (SELECT count(*) AS total FROM found) t "
                + "LEFT JOIN LATERAL (SELECT * FROM found WHERE " + where
                + " ORDER BY sort_key, id LIMIT :limit) p ON TRUE ORDER BY p.sort_key, p.id";

        long[] total = new long[1];
        List<Row> rows = new ArrayList<>();
        jdbc.query(sql, params, rs -> {
            total[0] = rs.getLong("total");
            if (rs.getObject("id") != null) {
                rows.add(row(rs));
            }
        });
        String next = null;
        if (rows.size() > size) {
            Row last = rows.get(size - 1);
            next = new CustomerCursor(last.sortKey(), last.item().id()).encode();
        }
        return new CustomerPage(rows.stream().limit(size).map(Row::item).toList(), next, total[0]);
    }

    private static String half(TodayScope.Scoped type, String where, String search, Map<String, Object> params) {
        String key = type.key();
        params.put(key + "Type", type.typeId());
        if (type.owner() != null) {
            params.put(key + "Owner", type.owner());
        }
        String matches = search.isEmpty() ? "TRUE" : "strpos(lower(concat_ws(chr(10), r.title, r.data->>'email', "
                + "r.data->>'phone', r.data->>'mobile', r.data->>'city', r.data->>'vat')), lower(:q)) > 0";
        // key è una delle due costanti di list, non arriva da chi chiama
        return "SELECT r.id, '" + key + "' AS object_key, r.title, lower(r.title) AS sort_key, "
                + "coalesce(nullif(r.data->>'phone', ''), r.data->>'mobile') AS phone, r.data->>'email' AS email, "
                + "r.data->>'city' AS city, r.data->>'vat' AS vat FROM record r "
                + "WHERE r.object_type_id = :" + key + "Type AND r.is_deleted = false AND "
                + (type.owner() == null ? "TRUE" : "r.owner_id = :" + key + "Owner") + " AND " + where + " AND " + matches;
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(new CustomerPage.Item(rs.getObject("id", UUID.class), rs.getString("object_key"),
                rs.getString("title"), rs.getString("phone"), rs.getString("email"), rs.getString("city"),
                rs.getString("vat")), rs.getString("sort_key"));
    }

    private static String clean(String text) {
        return text == null ? "" : text.replace("\0", "").strip();
    }
}
