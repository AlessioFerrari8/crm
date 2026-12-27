package it.northleap.backend.services.today;

import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class DueTodaySource implements TodaySource {

    private final TodayQuery query;
    private final TodayParts parts;

    @Override
    public String key() {
        return "today";
    }

    @Override
    public int order() {
        return 20;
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
        return query.block(key(), actor, parts.deadlines(actor, "= :today"), TodayQuery.params(actor, now), limit);
    }
}
