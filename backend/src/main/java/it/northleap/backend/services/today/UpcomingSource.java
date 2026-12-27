package it.northleap.backend.services.today;

import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Prossimi sette giorni, oggi escluso: attività, eventi, contratti in scadenza e rinnovi
@Component
@RequiredArgsConstructor
public class UpcomingSource implements TodaySource {

    private static final int DAYS = 7;

    private final TodayQuery query;
    private final TodayParts parts;
    private final TodayScope scope;

    @Override
    public String key() {
        return "upcoming";
    }

    @Override
    public int order() {
        return 60;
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
        Map<String, Object> params = TodayQuery.params(actor, now);
        params.put("tomorrow", TodayQuery.daysFrom(now, 1));
        params.put("until", TodayQuery.daysFrom(now, DAYS));
        String window = "BETWEEN :tomorrow AND :until";

        List<TodayQuery.Part> all = new ArrayList<>(parts.deadlines(actor, window));
        String start = "(" + TodaySql.day("r.data->>'start'") + ") " + window;
        parts.events(actor, "r.data->>'start'", start, params).ifPresent(all::add);
        ends(all, actor, "contract", "endDate", "coalesce(r.status, '') IN ('', 'active')");
        ends(all, actor, "service_contract", "endDate", "coalesce(r.status, '') NOT IN ('expired', 'terminated')");
        ends(all, actor, "subscription", "renewalDate", "coalesce(r.status, '') <> 'cancelled'");

        return query.block(key(), actor, all, params, limit).map(block -> new TodayBlock(block.key(), block.total(),
                block.items().stream().map(i -> new TodayItem(i.id(), i.objectKey(), i.title(), i.subtitle(), i.at(),
                        i.amount(), i.customer(), false, false, i.status())).toList()));
    }

    private void ends(List<TodayQuery.Part> parts, Actor actor, String key, String field, String open) {
        scope.read(actor, key).ifPresent(type -> parts.add(TodayQuery.Part.of(type, "r.data->>'" + field + "'",
                open + " AND (" + TodaySql.day("r.data->>'" + field + "'") + ") BETWEEN :tomorrow AND :until")));
    }
}
