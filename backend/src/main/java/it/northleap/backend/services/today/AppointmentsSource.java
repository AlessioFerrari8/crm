package it.northleap.backend.services.today;

import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class AppointmentsSource implements TodaySource {

    private final TodayQuery query;
    private final TodayParts parts;

    @Override
    public String key() {
        return "appointments";
    }

    @Override
    public int order() {
        return 30;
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
        params.put("dayStart", now.truncatedTo(ChronoUnit.DAYS).toInstant().toString());
        String startDay = "(" + TodaySql.day("r.data->>'start'") + ")";
        // di oggi, oppure cominciato prima e non ancora finito
        String when = startDay + " = :today OR (" + startDay + " < :today AND (" + TodaySql.instant("r.data->>'end'")
                + ") > CAST(:dayStart AS timestamptz))";
        // tutto il giorno o cominciato prima: l'ora non dice niente, va la sola data
        String at = "CASE WHEN r.data->>'allDay' = 'true' OR " + startDay + " < :today THEN " + startDay
                + " ELSE r.data->>'start' END";
        List<TodayQuery.Part> events = parts.events(actor, at, when, params).stream().toList();
        // in corso non vuol dire scaduto
        return query.block(key(), actor, events, params, limit).map(block -> new TodayBlock(block.key(),
                block.total(), block.items().stream().map(i -> new TodayItem(i.id(), i.objectKey(), i.title(),
                        i.subtitle(), i.at(), i.amount(), i.customer(), false, false, i.status())).toList()));
    }
}
