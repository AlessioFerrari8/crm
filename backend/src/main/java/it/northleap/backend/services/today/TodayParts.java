package it.northleap.backend.services.today;

import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Le righe che più blocchi condividono. `days` è il confronto sul giorno della riga, es. "< :today"
@Component
@RequiredArgsConstructor
public class TodayParts {

    private final TodayScope scope;
    private final ObjectTypeRepository objectTypeRepository;

    // mio: sono l'assegnatario, o non c'è assegnatario e il record è mio
    private static final String MINE = "(r.data->>'assignee' = :meText "
            + "OR (coalesce(r.data->>'assignee', '') = '' AND r.owner_id = :me))";

    // attività e promemoria miei ancora aperti, in quel giorno
    public List<TodayQuery.Part> deadlines(Actor actor, String days) {
        List<TodayQuery.Part> parts = new ArrayList<>();
        scope.read(actor, "task").ifPresent(type -> parts.add(TodayQuery.Part.of(type, "r.data->>'dueDate'",
                MINE + " AND coalesce(r.status, '') NOT IN ('done', 'completed', 'completato') AND ("
                        + TodaySql.day("r.data->>'dueDate'") + ") " + days)));
        // il promemoria che un'automazione crea da un'attività ripete l'attività: si mostra quella
        scope.read(actor, "reminder").ifPresent(type -> parts.add(TodayQuery.Part.of(type, "r.data->>'dueAt'",
                "r.owner_id = :me AND coalesce(r.data->>'done', '') <> 'true' "
                        + "AND coalesce(r.data->>'sourceObject', '') <> 'task' AND ("
                        + TodaySql.day("r.data->>'dueAt'") + ") " + days)));
        return parts;
    }

    // gli eventi miei o di nessuno (prenotazioni). Quelli che ripetono una mia attività, stesso titolo e stessa ora,
    // sono già in elenco come attività
    public Optional<TodayQuery.Part> events(Actor actor, String at, String when, Map<String, Object> params) {
        return scope.read(actor, "calendar_event").map(type -> {
            String mirrored = objectTypeRepository.findByKey("task").map(ObjectType::getId).map(taskType -> {
                params.put("taskType", taskType);
                return " AND NOT EXISTS (SELECT 1 FROM record t WHERE t.object_type_id = :taskType "
                        + "AND t.is_deleted = false AND t.title = r.title AND t.data->>'dueDate' = r.data->>'start')";
            }).orElse("");
            return new TodayQuery.Part(type, at, "CAST(NULL AS numeric)", "r.data->>'location'",
                    "(r.owner_id = :me OR r.owner_id IS NULL) AND (" + when + ")" + mirrored);
        });
    }
}
