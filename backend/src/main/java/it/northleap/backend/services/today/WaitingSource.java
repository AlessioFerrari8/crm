package it.northleap.backend.services.today;

import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Chi aspetta una risposta: i più vecchi per primi
@Component
@RequiredArgsConstructor
public class WaitingSource implements TodaySource {

    // un preventivo senza risposta si sollecita dopo una settimana
    private static final int QUOTE_DAYS = 7;

    private final TodayQuery query;
    private final TodayScope scope;

    @Override
    public String key() {
        return "waiting";
    }

    @Override
    public int order() {
        return 40;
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
        List<TodayQuery.Part> parts = new ArrayList<>();
        String created = TodaySql.iso("r.created_at");
        scope.read(actor, "ticket").ifPresent(type -> parts.add(TodayQuery.Part.of(type,
                "coalesce(nullif(r.data->>'receivedAt', ''), " + created + ")",
                "r.status = 'open' AND coalesce(r.data->>'assignee', '') IN ('', :meText)")));
        scope.read(actor, "lead").ifPresent(type -> parts.add(TodayQuery.Part.of(type, created, "r.status = 'new'")));
        String sent = "coalesce(nullif(r.data->>'sentAt', ''), nullif(r.data->>'quoteDate', ''), " + created + ")";
        scope.read(actor, "quote").ifPresent(type -> parts.add(new TodayQuery.Part(type, sent,
                TodaySql.money("r.data->>'total'"), "nullif(r.data->>'number', r.title)",
                "r.status = 'sent' AND coalesce(r.data->>'acceptedAt', '') = '' AND ("
                        + TodaySql.day(sent) + ") < :quoteLimit")));
        Map<String, Object> params = TodayQuery.params(actor, now);
        params.put("quoteLimit", TodayQuery.daysFrom(now, -QUOTE_DAYS));
        // in attesa non vuol dire in ritardo: niente rosso
        return query.block(key(), actor, parts, params, limit).map(block -> new TodayBlock(block.key(), block.total(),
                block.items().stream().map(i -> new TodayItem(i.id(), i.objectKey(), i.title(), i.subtitle(), i.at(),
                        i.amount(), i.customer(), false, false, i.status())).toList()));
    }
}
