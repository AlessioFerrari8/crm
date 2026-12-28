package app.crm.services.today;

import app.crm.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

// Esegue i blocchi fatti di record: una SELECT per tipo, unite, contate e tagliate dal database
@Component
@RequiredArgsConstructor
public class TodayQuery {

    public static final int ROWS = 5;
    public static final int ALL_ROWS = 200;
    private static final Set<String> COMPLETABLE = Set.of("task", "reminder");

    private final NamedParameterJdbcTemplate jdbc;
    private final TodayScope scope;

    // at, amount, subtitle e where sono SQL sull'alias r
    public record Part(TodayScope.Scoped type, String at, String amount, String subtitle, String where) {
        public static Part of(TodayScope.Scoped type, String at, String where) {
            return new Part(type, at, "CAST(NULL AS numeric)", "CAST(NULL AS text)", where);
        }
    }

    private record Row(UUID id, String objectKey, String title, String status, boolean completable, String at, String day,
                       BigDecimal amount, String subtitle, String company, String contact, long total) {
    }

    // :me, :meText, :today e :zone, che ogni parte può usare
    public static Map<String, Object> params(Actor actor, ZonedDateTime now) {
        Map<String, Object> params = new HashMap<>();
        params.put("me", actor.id());
        params.put("meText", actor.id().toString());
        params.put("today", now.toLocalDate().toString());
        params.put("zone", now.getZone().getId());
        return params;
    }

    // vuoto quando non ci sono parti (nessun permesso) o non ci sono righe
    public List<TodayItem> run(Actor actor, List<Part> parts, Map<String, Object> params, int limit, long[] total) {
        if (parts.isEmpty()) {
            return List.of();
        }
        Map<String, Object> bound = new HashMap<>(params);
        bound.put("limit", limit);
        List<String> selects = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            bound.put("type" + i, part.type().typeId());
            bound.put("key" + i, part.type().key());
            // solo attività e promemoria si chiudono con la spunta, e solo da chi li può modificare
            String completable = COMPLETABLE.contains(part.type().key())
                    ? scope.write(actor, part.type().key()).map(w -> w.condition("r", "me")).orElse("FALSE") : "FALSE";
            if (part.type().owner() != null) {
                bound.put("owner" + i, part.type().owner());
            }
            selects.add("SELECT r.id, CAST(:key" + i + " AS text) AS object_key, r.title, r.status, " + completable + " AS completable, "
                    + part.at() + " AS at, " + part.amount() + " AS amount, " + part.subtitle() + " AS subtitle, "
                    + "r.data->>'company' AS company, r.data->>'contact' AS contact "
                    + "FROM record r WHERE r.object_type_id = :type" + i + " AND r.is_deleted = false AND "
                    + part.type().condition("r", "owner" + i) + " AND (" + part.where() + ")");
        }
        String sql = "SELECT u.*, " + TodaySql.day("u.at") + " AS day, count(*) OVER () AS total FROM ("
                + String.join(" UNION ALL ", selects) + ") u ORDER BY day, at, id LIMIT :limit";
        List<Row> rows = jdbc.query(sql, bound, (rs, n) -> row(rs));
        total[0] = rows.isEmpty() ? 0 : rows.getFirst().total();

        Map<UUID, TodayItem.Customer> customers = customers(actor, rows.stream()
                .flatMap(r -> Stream.of(r.company(), r.contact())).toList());
        String today = String.valueOf(params.get("today"));
        return rows.stream()
                .map(r -> new TodayItem(r.id(), r.objectKey(), r.title(), r.subtitle(), r.at(), r.amount(),
                        customer(customers, r.company(), r.contact()),
                        r.day() != null && r.day().compareTo(today) < 0, r.completable(), r.status()))
                .toList();
    }

    // il blocco con la sua chiave, o niente se è vuoto
    public Optional<TodayBlock> block(String key, Actor actor, List<Part> parts, Map<String, Object> params,
                                                int limit) {
        long[] total = new long[1];
        List<TodayItem> items = run(actor, parts, params, limit, total);
        return items.isEmpty() ? Optional.empty() : Optional.of(new TodayBlock(key, total[0], items));
    }

    // il cliente di una riga: l'azienda, altrimenti il contatto, e solo se l'attore lo può leggere
    public Map<UUID, TodayItem.Customer> customers(Actor actor, List<String> references) {
        Set<UUID> ids = new LinkedHashSet<>();
        references.stream().map(TodayQuery::uuid).filter(Objects::nonNull).forEach(ids::add);
        Map<UUID, TodayItem.Customer> found = new HashMap<>();
        if (ids.isEmpty()) {
            return found;
        }
        for (String key : List.of("company", "contact")) {
            scope.read(actor, key).ifPresent(type -> {
                Map<String, Object> params = new HashMap<>(Map.of("type", type.typeId(), "ids", ids));
                params.put("owner", type.owner());
                jdbc.query("SELECT r.id, r.title FROM record r WHERE r.object_type_id = :type AND r.is_deleted = false "
                        + "AND r.id IN (:ids) AND " + type.condition("r", "owner"), params, rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    found.put(id, new TodayItem.Customer(id, key, rs.getString("title")));
                });
            });
        }
        return found;
    }

    public static TodayItem.Customer customer(Map<UUID, TodayItem.Customer> found, String company, String contact) {
        TodayItem.Customer customer = found.get(uuid(company));
        return customer != null ? customer : found.get(uuid(contact));
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("object_key"), rs.getString("title"),
                rs.getString("status"), rs.getBoolean("completable"), rs.getString("at"), rs.getString("day"),
                rs.getBigDecimal("amount"), rs.getString("subtitle"), rs.getString("company"),
                rs.getString("contact"), rs.getLong("total"));
    }

    // valori di relazione scritti male o multipli non sono un cliente
    private static UUID uuid(String value) {
        if (value == null || value.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static String daysFrom(ZonedDateTime now, int days) {
        return now.toLocalDate().plusDays(days).toString();
    }
}
