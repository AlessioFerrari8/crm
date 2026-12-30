package app.crm.timeline;

import app.crm.dtos.ObjectTypeView;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.security.Actor;
import app.crm.services.today.TodayBlock;
import app.crm.services.today.TodayItem;
import app.crm.services.today.TodayQuery;
import app.crm.services.today.TodayScope;
import app.crm.services.today.TodaySource;
import app.crm.services.today.TodaySql;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// "Da ricontattare": i clienti con una trattativa aperta o un preventivo inviato di cui nessuno si sta occupando, cioè senza un
// passo già previsto e senza contatti da due settimane
@Component
@RequiredArgsConstructor
class RecontactToday implements TodaySource {

    private static final int DAYS = 14;
    private static final String NOBODY = "SELECT NULL AS key, CAST(NULL AS uuid) AS id, NULL AS title WHERE FALSE";

    private final NamedParameterJdbcTemplate jdbc;
    private final TodayScope scope;
    private final RecordRelations relations;
    private final ActivityAccessService access;
    private final ObjectTypeRepository objectTypes;
    private final RequestLanguage language;

    @Override
    public String key() {
        return "recontact";
    }

    @Override
    public int order() {
        return 50;
    }

    @Override
    public Optional<TodayBlock> load(Actor actor, ZonedDateTime now) {
        return load(actor, now, TodayQuery.ROWS);
    }

    @Override
    public Optional<TodayBlock> loadAll(Actor actor, ZonedDateTime now) {
        return load(actor, now, TodayQuery.ALL_ROWS);
    }

    private Optional<TodayBlock> load(Actor actor, ZonedDateTime now, int limit) {
        // senza leggere le attività ogni cliente sembrerebbe dimenticato
        if (!access.canReadAny(actor)) return Optional.empty();
        Map<String, Object> params = new HashMap<>(Map.of("me", actor.id(), "zone", now.getZone().getId(), "now", now.toOffsetDateTime(),
                "silentSince", now.minusDays(DAYS).toOffsetDateTime(), "limit", limit));
        Optional<String> companies = select(actor, "company", "r.id, r.title", "TRUE", params);
        Optional<String> contacts = select(actor, "contact", "r.id, r.title", "TRUE", params);
        List<String> deals = new ArrayList<>();
        select(actor, "opportunity", deal("r.title", "amount", "r.created_at"),
                "coalesce(r.status, '') NOT IN ('won', 'lost')", params).ifPresent(deals::add);
        // mandare un preventivo è farsi sentire
        select(actor, "quote", deal("coalesce(nullif(r.data->>'number', ''), r.title)", "total", "coalesce(" + TimelineSql.moment("sentAt") + ", "
                        + TimelineSql.moment("quoteDate") + ", r.created_at)"),
                "r.status = 'sent' AND coalesce(r.data->>'acceptedAt', '') = ''", params).ifPresent(deals::add);
        if (deals.isEmpty() || companies.isEmpty() && contacts.isEmpty()) return Optional.empty();

        // Il cliente è l'azienda, o la persona se l'azienda manca o non si può leggere. Con più trattative conta la più recente, e
        // quelle nuove vengono prima: le più vecchie sono già in cima ad "Aspettano una risposta"
        String dealt = "WITH deal AS (" + String.join(" UNION ALL ", deals) + "), company AS (" + companies.orElse(NOBODY) + "), "
                + "contact AS (" + contacts.orElse(NOBODY) + "), dealt AS (SELECT DISTINCT ON (coalesce(c.id, p.id)) coalesce(c.id, p.id) AS id, "
                + "coalesce(c.key, p.key) AS key, coalesce(c.title, p.title) AS title, d.key AS deal, d.title AS reason, d.amount, d.since "
                + "FROM deal d LEFT JOIN company c ON c.id = d.company LEFT JOIN contact p ON p.id = d.contact "
                + "WHERE coalesce(c.id, p.id) IS NOT NULL ORDER BY coalesce(c.id, p.id), d.since DESC), ";
        String touched = "SELECT c.root FROM (" + SummaryService.ACTIVITIES + SummaryService.REQUESTS + ") c(root, at, kind, direction, author) "
                + "WHERE c.at >= :silentSince UNION SELECT s.root FROM (" + SummaryService.STEPS + ") s";
        Map<String, String> labels = Map.of("opportunity", label("opportunity"), "quote", label("quote"));
        long[] total = new long[1];
        List<TodayItem> items = jdbc.query(dealt + relations.customersSql(actor, touched, params) + " SELECT d.*, " + TodaySql.iso("d.since")
                + " AS at, count(*) OVER () AS total FROM dealt d WHERE d.since < :silentSince AND d.id NOT IN (SELECT id FROM customers) "
                + "ORDER BY d.since DESC, d.id LIMIT :limit", params, (rs, n) -> {
            total[0] = rs.getLong("total");
            return new TodayItem(rs.getObject("id", UUID.class), rs.getString("key"), rs.getString("title"),
                    labels.get(rs.getString("deal")) + " " + rs.getString("reason"), rs.getString("at"), rs.getBigDecimal("amount"), null,
                    false, false, null);
        });
        return items.isEmpty() ? Optional.empty() : Optional.of(new TodayBlock(key(), total[0], items));
    }

    // vuoto se il tipo è spento o non si può leggere
    private Optional<String> select(Actor actor, String type, String columns, String where, Map<String, Object> params) {
        return scope.read(actor, type).map(scoped -> {
            params.put(type, scoped.typeId());
            return "SELECT '" + type + "' AS key, " + columns + " FROM record r WHERE r.object_type_id = :" + type
                    + " AND r.is_deleted = false AND " + scoped.condition("r", "me") + " AND " + where;
        });
    }

    private static String deal(String title, String amount, String since) {
        return title + " AS title, " + TodaySql.money("r.data->>'" + amount + "'") + " AS amount, " + since + " AS since, "
                + uuid("company") + " AS company, " + uuid("contact") + " AS contact";
    }

    private static String uuid(String field) {
        return "CASE WHEN pg_input_is_valid(r.data->>'" + field + "', 'uuid') THEN CAST(r.data->>'" + field + "' AS uuid) END";
    }

    private String label(String type) {
        return objectTypes.findByKey(type).map(t -> ObjectTypeView.label(t, language.current())).orElse(type);
    }
}
