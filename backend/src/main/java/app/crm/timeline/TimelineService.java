package app.crm.timeline;

import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.security.Actor;
import app.crm.services.RecordAccessService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class TimelineService {

    // le modifiche ai campi si vedono solo se richieste
    static final String CHANGE = "change";
    private static final int MAX_LIMIT = 100;

    private final RecordAccessService recordAccess;
    private final RecordRelations relations;
    private final List<TimelineSource> sources;
    private final Set<String> kinds;
    private final String timezone;

    public TimelineService(RecordAccessService recordAccess, RecordRelations relations, List<TimelineSource> sources,
                           @Value("${app.timezone:Europe/Rome}") String timezone) {
        this.recordAccess = recordAccess;
        this.relations = relations;
        this.sources = sources;
        this.timezone = timezone;
        this.kinds = sources.stream().flatMap(s -> s.kinds().stream()).collect(Collectors.toUnmodifiableSet());
    }

    public TimelinePage page(Actor actor, UUID recordId, String cursor, int limit, Collection<String> asked, boolean withRelated) {
        Record opened = recordAccess.assertReadable(actor, recordId);
        TimelineCursor before = TimelineCursor.decode(cursor);
        int size = Math.clamp(limit, 1, MAX_LIMIT);
        Set<String> wanted = wanted(asked);
        Map<UUID, TimelineItem.Origin> related = !withRelated ? Map.of() : relations.related(actor, opened).stream()
                .map(r -> new TimelineItem.Origin(r.id(), r.objectKey(), r.title()))
                .collect(Collectors.toMap(TimelineItem.Origin::id, Function.identity()));

        // uno in più: dice se c'è un'altra pagina
        TimelineQuery query = new TimelineQuery(actor, opened, related, wanted, before, size + 1, ZoneId.of(timezone));
        List<TimelineItem> found = sources.stream().filter(s -> !Collections.disjoint(s.kinds(), wanted))
                .flatMap(s -> s.fetch(query).stream()).sorted(TimelineItem.NEWEST_FIRST).toList();
        if (found.size() <= size) return new TimelinePage(found, null);
        TimelineItem last = found.get(size - 1);
        return new TimelinePage(List.copyOf(found.subList(0, size)), new TimelineCursor(last.at(), last.id()).encode());
    }

    private Set<String> wanted(Collection<String> asked) {
        if (asked == null || asked.isEmpty()) {
            Set<String> all = new HashSet<>(kinds);
            all.remove(CHANGE);
            return all;
        }
        if (!kinds.containsAll(asked)) throw new ApiException(HttpStatus.BAD_REQUEST, "PARAMETER_INVALID", Map.of("name", "kinds"));
        return Set.copyOf(asked);
    }
}
