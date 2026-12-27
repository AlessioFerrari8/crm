package it.northleap.backend.customers;

import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.RateLimiter;
import it.northleap.backend.services.today.TodayScope;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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

    private static final int SIMILAR = 3;
    private static final int PHONE_DIGITS = 9;
    private static final int MIN_NAME = 3;

    private final NamedParameterJdbcTemplate jdbc;
    private final TodayScope scope;
    // per utente e non per indirizzo: la ricerca dei simili parte mentre si scrive e da un ufficio escono in tanti
    private final RateLimiter similarLimiter = new RateLimiter(60, 60);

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

    // chi somiglia a quello che si sta scrivendo, per non creare un doppione. Solo tra i record che l'attore può leggere
    public List<SimilarCustomer> similar(Actor actor, String email, String phone, String vat, String name,
                                         UUID excludeId) {
        if (!similarLimiter.allow(String.valueOf(actor.id()))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Troppe richieste, riprova più tardi");
        }
        Map<String, Object> params = new HashMap<>();
        // condizioni dalla più forte alla più debole: la posizione è il peso
        Map<String, String> reasons = new LinkedHashMap<>();
        String mail = clean(email).toLowerCase(Locale.ROOT);
        if (!mail.isEmpty()) {
            params.put("email", mail);
            reasons.put("email", "lower(btrim(r.data->>'email')) = :email");
        }
        String number = digits(phone);
        if (number.length() >= PHONE_DIGITS) {
            params.put("phone", number.substring(number.length() - PHONE_DIGITS));
            reasons.put("phone", "(" + lastDigits("r.data->>'phone'") + " = :phone OR "
                    + lastDigits("r.data->>'mobile'") + " = :phone)");
        }
        String vatNumber = digits(vat);
        if (!vatNumber.isEmpty()) {
            params.put("vat", vatNumber);
            reasons.put("vat", onlyDigits("r.data->>'vat'") + " = :vat");
        }
        String title = clean(name);
        if (title.length() >= MIN_NAME) {
            params.put("name", title);
            reasons.put("name", "similarity(r.title, :name) >= 0.6");
        }
        if (reasons.isEmpty()) {
            return List.of();
        }

        StringBuilder rank = new StringBuilder("CASE");
        StringBuilder reason = new StringBuilder("CASE");
        int position = 0;
        for (Map.Entry<String, String> entry : reasons.entrySet()) {
            rank.append(" WHEN ").append(entry.getValue()).append(" THEN ").append(position++);
            reason.append(" WHEN ").append(entry.getValue()).append(" THEN '").append(entry.getKey()).append('\'');
        }
        String closeness = reasons.containsKey("name") ? "similarity(r.title, :name)" : "0";
        String excluded = "TRUE";
        if (excludeId != null) {
            excluded = "r.id <> :excludeId";
            params.put("excludeId", excludeId);
        }
        List<String> selects = new ArrayList<>();
        for (String key : List.of("company", "contact", "lead")) {
            TodayScope.Scoped type = scope.read(actor, key).orElse(null);
            if (type == null) {
                continue;
            }
            selects.add("SELECT r.id, '" + key + "' AS object_key, r.title, r.data->>'city' AS city, "
                    + reason + " END AS reason, " + rank + " END AS strength, " + closeness + " AS closeness "
                    + "FROM record r WHERE " + readable(type, params) + " AND " + excluded
                    + " AND (" + String.join(" OR ", reasons.values()) + ")");
        }
        if (selects.isEmpty()) {
            return List.of();
        }
        params.put("limit", SIMILAR);
        String sql = String.join(" UNION ALL ", selects) + " ORDER BY strength, closeness DESC, title, id LIMIT :limit";
        return jdbc.query(sql, params, (rs, n) -> new SimilarCustomer(rs.getObject("id", UUID.class),
                rs.getString("object_key"), rs.getString("title"), rs.getString("city"), rs.getString("reason")));
    }

    private static String onlyDigits(String text) {
        return "regexp_replace(" + text + ", '[^0-9]', '', 'g')";
    }

    private static String lastDigits(String text) {
        return "right(" + onlyDigits(text) + ", " + PHONE_DIGITS + ")";
    }

    private static String digits(String text) {
        return text == null ? "" : text.replaceAll("[^0-9]", "");
    }

    // tipo, record vivo e scope OWN. La chiave è una costante di questa classe, non arriva da chi chiama
    private static String readable(TodayScope.Scoped type, Map<String, Object> params) {
        String key = type.key();
        params.put(key + "Type", type.typeId());
        if (type.owner() != null) {
            params.put(key + "Owner", type.owner());
        }
        return "r.object_type_id = :" + key + "Type AND r.is_deleted = false"
                + (type.owner() == null ? "" : " AND r.owner_id = :" + key + "Owner");
    }

    private static String half(TodayScope.Scoped type, String where, String search, Map<String, Object> params) {
        String key = type.key();
        String matches = search.isEmpty() ? "TRUE" : "strpos(lower(concat_ws(chr(10), r.title, r.data->>'email', "
                + "r.data->>'phone', r.data->>'mobile', r.data->>'city', r.data->>'vat')), lower(:q)) > 0";
        return "SELECT r.id, '" + key + "' AS object_key, r.title, lower(r.title) AS sort_key, "
                + "coalesce(nullif(r.data->>'phone', ''), r.data->>'mobile') AS phone, r.data->>'email' AS email, "
                + "r.data->>'city' AS city, r.data->>'vat' AS vat FROM record r "
                + "WHERE " + readable(type, params) + " AND " + where + " AND " + matches;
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
