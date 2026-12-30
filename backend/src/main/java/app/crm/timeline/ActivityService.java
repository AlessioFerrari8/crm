package app.crm.timeline;

import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.modules.ModuleService;
import app.crm.repositories.FileObjectRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import app.crm.services.RecordAccessService;
import app.crm.services.RecordsService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Transactional
public class ActivityService {

    static final String MEETING = "meeting";
    // tipo -> canale se non viene detto
    static final Map<String, String> KINDS = Map.of("email", "email", "call", "phone", MEETING, "in_person", "chat", "other");
    private static final Set<String> CHANNELS = Set.of("phone", "whatsapp", "sms", "telegram", "video", "in_person", "email", "other");
    private static final Set<String> DIRECTIONS = Set.of("in", "out");
    private static final Set<String> OUTCOMES = Set.of("answered", "no_answer", "call_back", "done");

    private static final int MAX_SUBJECT = 200;
    // ci sta una conversazione incollata intera
    private static final int MAX_BODY = 100_000;
    private static final int MAX_MINUTES = 24 * 60;
    private static final int MAX_RECORDS = 50;
    // l'orologio di chi scrive può essere un po' avanti
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private final ActivityRepository activities;
    private final ActivityLinkRepository links;
    private final ActivityAccessService access;
    private final RecordAccessService recordAccess;
    private final RecordRepository records;
    private final RecordsService recordsService;
    private final RecordRelations relations;
    private final FileObjectRepository files;
    private final AuthorNames authorNames;
    private final ModuleService modules;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public ActivityView view(Actor actor, UUID id) {
        return view(actor, access.assertReadable(actor, id), null);
    }

    public ActivityView create(Actor actor, ActivityDto dto, String ip) {
        access.assertCanWrite(actor);
        if (dto.kind() == null || !KINDS.containsKey(dto.kind())) throw invalid("ACTIVITY_KIND_UNKNOWN");
        // un canale spento non prende niente di nuovo; quello che c'è già si legge e si corregge
        String module = ChannelModules.of(dto.kind(), dto.channel());
        if (module != null) modules.assertEnabled(module);
        if (dto.eventId() != null && !MEETING.equals(dto.kind())) throw invalid("ACTIVITY_EVENT_NOT_MEETING");
        Record event = dto.eventId() == null ? null : openEvent(actor, dto.eventId());
        List<Record> about = about(actor, dto, event);
        if (about.isEmpty()) throw invalid("ACTIVITY_WITHOUT_RECORDS");

        Instant occurredAt = dto.occurredAt() != null ? dto.occurredAt() : event != null ? startOf(event) : Instant.now();
        Activity activity = record(new NewActivity(dto.kind(), oneOf(dto.direction(), DIRECTIONS, "ACTIVITY_DIRECTION_UNKNOWN"),
                dto.channel() == null ? KINDS.get(dto.kind()) : oneOf(dto.channel(), CHANNELS, "ACTIVITY_CHANNEL_UNKNOWN"),
                subject(dto, event), text(dto.body(), MAX_BODY), null, past(occurredAt), minutes(dto.durationMin()),
                oneOf(dto.outcome(), OUTCOMES, "ACTIVITY_OUTCOME_UNKNOWN"), "done",
                actor.type() == ActorType.APIKEY ? "api" : "manual", actor.id(), authorNames.of(actor), dto.eventId(),
                about.stream().map(Record::getId).toList()));

        UUID task = dto.nextTask() == null ? null : createTask(actor, about.getFirst(), dto.nextTask(), ip);
        return view(actor, activity, task);
    }

    // la strada interna, senza permessi: li controlla chi chiama
    public Activity record(NewActivity asked) {
        Activity activity = new Activity();
        activity.setKind(asked.kind());
        activity.setDirection(asked.direction());
        activity.setChannel(asked.channel());
        activity.setSubject(asked.subject());
        activity.setBodyText(asked.bodyText());
        activity.setBodyHtml(asked.bodyHtml());
        activity.setOccurredAt(asked.occurredAt());
        activity.setDurationMin(asked.durationMin());
        activity.setOutcome(asked.outcome());
        activity.setStatus(asked.status());
        activity.setSource(asked.source());
        activity.setAuthorId(asked.authorId());
        activity.setAuthorName(asked.authorName());
        activity.setEventId(asked.eventId());
        Activity saved = activities.save(activity);

        Set<UUID> recordIds = new LinkedHashSet<>(asked.recordIds());
        // chi legge l'evento ne legge l'esito, e dove si vede l'uno si vede l'altro
        if (asked.eventId() != null) recordIds.add(asked.eventId());
        UUID main = recordIds.iterator().next();
        for (UUID recordId : recordIds) {
            links.save(new ActivityLink(saved.getId(), recordId,
                    recordId.equals(main) ? ActivityLink.MAIN : ActivityLink.PARTICIPANT));
        }
        events.publishEvent(new ActivityRecorded(saved, List.copyOf(recordIds)));
        return saved;
    }

    // le attività di un record compaiono anche sugli altri: una richiesta diventata cliente
    public void addLinks(UUID fromRecord, Collection<UUID> toRecords) {
        links.flush();
        toRecords.forEach(to -> links.copy(fromRecord, to));
    }

    public ActivityView update(Actor actor, UUID id, ActivityDto dto) {
        Activity activity = access.assertEditable(actor, id);
        if (dto.kind() != null) {
            if (!KINDS.containsKey(dto.kind())) throw invalid("ACTIVITY_KIND_UNKNOWN");
            if (activity.getEventId() != null && !MEETING.equals(dto.kind())) throw invalid("ACTIVITY_EVENT_NOT_MEETING");
            activity.setKind(dto.kind());
        }
        if (dto.direction() != null) activity.setDirection(oneOf(dto.direction(), DIRECTIONS, "ACTIVITY_DIRECTION_UNKNOWN"));
        if (dto.channel() != null) activity.setChannel(oneOf(dto.channel(), CHANNELS, "ACTIVITY_CHANNEL_UNKNOWN"));
        if (dto.subject() != null) activity.setSubject(text(dto.subject(), MAX_SUBJECT));
        if (dto.body() != null) activity.setBodyText(text(dto.body(), MAX_BODY));
        if (dto.occurredAt() != null) activity.setOccurredAt(past(dto.occurredAt()));
        if (dto.durationMin() != null) activity.setDurationMin(minutes(dto.durationMin()));
        if (dto.outcome() != null) activity.setOutcome(oneOf(dto.outcome(), OUTCOMES, "ACTIVITY_OUTCOME_UNKNOWN"));
        return view(actor, activities.saveAndFlush(activity), null);
    }

    public void delete(Actor actor, UUID id) {
        access.assertEditable(actor, id).setDeleted(true);
    }

    private ActivityView view(Actor actor, Activity a, UUID nextTask) {
        List<ActivityView.LinkedRecord> about = access.readableRecords(actor, a.getId()).entrySet().stream()
                .map(e -> new ActivityView.LinkedRecord(e.getKey().getId(), e.getKey().getObjectType().getKey(),
                        e.getKey().getTitle(), e.getValue())).toList();
        // l'evento è fra i record collegati: chi non lo può aprire non ne vede nemmeno l'id
        UUID eventId = about.stream().map(ActivityView.LinkedRecord::id).filter(id -> id.equals(a.getEventId())).findFirst().orElse(null);
        return new ActivityView(a.getId(), a.getKind(), a.getDirection(), a.getChannel(), a.getSubject(), a.getBodyText(),
                a.getOccurredAt(), a.getDurationMin(), a.getOutcome(), a.getStatus(), a.getSource(), a.getAuthorId(),
                a.getAuthorName(), eventId, about,
                files.findByActivityIdOrderByCreatedAt(a.getId()).stream().map(TimelineFile::of).toList(),
                a.getCreatedAt(), a.getUpdatedAt(), access.canEdit(actor, a.getAuthorId()), nextTask);
    }

    private Record openEvent(Actor actor, UUID eventId) {
        Record event = recordAccess.assertReadable(actor, eventId);
        if (!"calendar_event".equals(event.getObjectType().getKey())) throw invalid("ACTIVITY_EVENT_INVALID");
        // due persone che scrivono insieme l'esito della stessa riunione: la seconda aspetta e trova il primo
        records.lockAll(List.of(eventId));
        if (activities.existsByEventIdAndIsDeletedFalse(eventId)) {
            throw new ApiException(HttpStatus.CONFLICT, "ACTIVITY_EVENT_TAKEN");
        }
        return event;
    }

    // i record chiesti. Per un evento, se non vengono detti, il suo cliente e la scheda da cui è nato; se non ne ha parla di sé
    private List<Record> about(Actor actor, ActivityDto dto, Record event) {
        List<UUID> ids = dto.recordIds() == null ? List.of() : dto.recordIds().stream().distinct().toList();
        if (ids.size() > MAX_RECORDS) throw new ApiException(HttpStatus.BAD_REQUEST, "ACTIVITY_TOO_MANY_RECORDS", Map.of("limit", MAX_RECORDS));
        if (!ids.isEmpty() || event == null) return ids.stream().map(id -> recordAccess.assertReadable(actor, id)).toList();
        RecordRelations.Party party = relations.partyOf(event);
        List<Record> found = Stream.of(party.contact(), party.company(), RecordRelations.uuid(event.getData().get(AboutField.KEY)))
                .flatMap(id -> readable(actor, id).stream()).toList();
        return found.isEmpty() ? List.of(event) : found;
    }

    private Optional<Record> readable(Actor actor, UUID id) {
        return Optional.ofNullable(id).flatMap(records::findByIdAndIsDeletedFalse).filter(recordAccess.readable(actor));
    }

    // con i permessi di chi scrive: chi non può creare attività da fare non registra nemmeno la chiamata
    private UUID createTask(Actor actor, Record about, ActivityDto.NextTask next, String ip) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", next.title());
        data.put("dueDate", next.dueDate());
        if (actor.type() == ActorType.USER) data.put("assignee", actor.id().toString());
        RecordRelations.Party party = relations.partyOf(about);
        // un cliente che chi scrive non vede non si può collegare
        readable(actor, party.company()).ifPresent(r -> data.put("company", r.getId().toString()));
        readable(actor, party.contact()).ifPresent(r -> data.put("contact", r.getId().toString()));
        switch (about.getObjectType().getKey()) {
            case "company", "contact" -> { }
            case "project" -> data.put("project", about.getId().toString());
            default -> data.put(AboutField.KEY, about.getId().toString());
        }
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(data);
        return recordsService.create(actor, "task", dto, ip).getId();
    }

    // senza un oggetto suo l'esito prende il nome della riunione
    private static String subject(ActivityDto dto, Record event) {
        String subject = text(dto.subject(), MAX_SUBJECT);
        if (subject != null || event == null) return subject;
        return event.getTitle().substring(0, Math.min(MAX_SUBJECT, event.getTitle().length()));
    }

    private static Instant startOf(Record event) {
        try {
            return Instant.parse(String.valueOf(event.getData().get("start")));
        } catch (DateTimeParseException e) {
            return Instant.now(); // un orario scritto male non impedisce di dire com'è andata
        }
    }

    // quello che deve ancora succedere è un evento o un'attività da fare
    private static Instant past(Instant at) {
        if (at.isAfter(Instant.now().plus(CLOCK_SKEW))) throw invalid("ACTIVITY_IN_FUTURE");
        return at;
    }

    private static Integer minutes(Integer minutes) {
        if (minutes == null || minutes == 0) return null;
        if (minutes < 0 || minutes > MAX_MINUTES) throw new ApiException(HttpStatus.BAD_REQUEST, "ACTIVITY_DURATION_INVALID", Map.of("limit", MAX_MINUTES));
        return minutes;
    }

    private static String text(String text, int limit) {
        // Postgres non accetta il carattere nullo in un testo
        String clean = text == null ? "" : text.replace("\0", "").strip();
        if (clean.length() > limit) throw new ApiException(HttpStatus.BAD_REQUEST, "ACTIVITY_TEXT_TOO_LONG", Map.of("limit", limit));
        return clean.isEmpty() ? null : clean;
    }

    private static String oneOf(String value, Set<String> allowed, String code) {
        if (value == null || value.isEmpty()) return null;
        if (!allowed.contains(value)) throw invalid(code);
        return value;
    }

    private static ApiException invalid(String code) {
        return new ApiException(HttpStatus.BAD_REQUEST, code);
    }
}
