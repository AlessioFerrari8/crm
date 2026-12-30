package app.crm.timeline;

import app.crm.modules.ModuleService;
import app.crm.security.Actor;
import app.crm.services.today.TodayBlock;
import app.crm.services.today.TodayItem;
import app.crm.services.today.TodayParts;
import app.crm.services.today.TodayQuery;
import app.crm.services.today.TodaySource;
import app.crm.services.today.TodaySql;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// "Com'è andata?": le mie riunioni con un cliente finite da poco, senza un esito
@Component
@RequiredArgsConstructor
class OutcomeToday implements TodaySource {

    private static final int DAYS = 7;
    // una riunione senza cliente né scheda di origine è un impegno, non un contatto
    private static final String WITH_CUSTOMER = "coalesce(nullif(r.data->>'company', ''), nullif(r.data->>'contact', ''), "
            + "nullif(r.data->>'" + AboutField.KEY + "', '')) IS NOT NULL";
    private static final String UNTOLD = "NOT EXISTS (SELECT 1 FROM activity a WHERE a.event_id = r.id AND a.is_deleted = false)";

    private final TodayQuery query;
    private final TodayParts parts;
    private final ActivityAccessService access;
    private final ModuleService modules;

    @Override
    public String key() {
        return "outcome";
    }

    @Override
    public int order() {
        return 35;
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
        // chi non può scrivere com'è andata non ha niente da fare qui
        if (!access.canWrite(actor) || !modules.isEnabled("channel_meetings")) return Optional.empty();
        Map<String, Object> params = TodayQuery.params(actor, now);
        params.put("endedFrom", now.minusDays(DAYS).toOffsetDateTime());
        params.put("endedBy", now.toOffsetDateTime());
        String when = WITH_CUSTOMER + " AND " + TimelineSql.EVENT_END + " BETWEEN :endedFrom AND :endedBy AND " + UNTOLD;
        String at = "CASE WHEN r.data->>'allDay' = 'true' THEN " + TodaySql.day("r.data->>'start'") + " ELSE r.data->>'start' END";
        List<TodayQuery.Part> events = parts.events(actor, at, when, params).stream().toList();
        // passata non vuol dire in ritardo: niente rosso
        return query.block(key(), actor, events, params, limit).map(block -> new TodayBlock(block.key(), block.total(),
                block.items().stream().map(i -> new TodayItem(i.id(), i.objectKey(), i.title(), i.subtitle(), i.at(),
                        i.amount(), i.customer(), false, false, i.status())).toList()));
    }
}
