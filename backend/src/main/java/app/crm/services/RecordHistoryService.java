package app.crm.services;

import app.crm.dtos.HistoryEntry;
import app.crm.dtos.ObjectTypeView;
import app.crm.entities.AuditLog;
import app.crm.entities.FieldType;
import app.crm.entities.Record;
import app.crm.entities.UserPreference;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.AuditLogRepository;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.UserRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

// la cronologia dentro la scheda, con gli stessi permessi della scheda (findOne), non quelli di /api/logs
@Service
@RequiredArgsConstructor
public class RecordHistoryService {

    private final RecordsService recordsService;
    private final AuditLogRepository auditLogRepository;
    private final ObjectTypeRepository objectTypeRepository;
    private final ObjectTypeViews objectTypeViews;
    private final UserRepository userRepository;
    private final RelationTitleService relationTitleService;
    private final RecordAccessService recordAccess;
    private final UserPreferenceService userPreferenceService;
    private final MoneyFormatter fmt;
    private final Messages messages;
    private final RequestLanguage language;

    @Value("${app.timezone:Europe/Rome}")
    private String timezone;

    public HistoryEntry.Page history(Actor actor, String key, UUID id, int page, int size) {
        recordsService.findOne(actor, key, id);
        Page<AuditLog> logs = auditLogRepository.findByResourceAndResourceIdOrderByCreatedAtDesc(
                key, id.toString(), PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100)));
        return new HistoryEntry.Page(describe(actor, logs.getContent()), logs.getNumber(), logs.getTotalPages());
    }

    // le righe del registro a parole, una per una e nello stesso ordine, anche di tipi diversi. Che i loro record si possano
    // leggere lo ha già controllato chi chiama
    public List<HistoryEntry> describe(Actor actor, Collection<AuditLog> logs) {
        Map<String, Map<String, ObjectTypeView.Field>> types = new HashMap<>();
        logs.stream().map(AuditLog::getResource).distinct().forEach(key -> types.put(key, fieldsOf(key)));
        // una chiave API non ha preferenze: valgono quelle di partenza
        UserPreference pref = actor.type() == ActorType.USER ? userPreferenceService.get(actor) : new UserPreference();

        // gli UUID delle relation diventano titoli, tutti in una query per pagina, e solo quelli dei record che chi legge può aprire
        Set<UUID> ids = new HashSet<>();
        logs.forEach(l -> diffSides(l).forEach(side -> side.forEach((k, v) -> {
            ObjectTypeView.Field f = types.get(l.getResource()).get(k);
            if (f != null && f.type() == FieldType.RELATION) relationTitleService.collectIds(v, ids);
        })));
        Texts texts = new Texts(relationTitleService.titlesOf(ids, recordAccess.readable(actor)), pref, new HashMap<>());

        return logs.stream().map(l -> new HistoryEntry(action(l.getAction()), author(l, texts.users()), l.getCreatedAt(),
                changes(l, types.get(l.getResource()), texts))).toList();
    }

    // quello che serve a scrivere i valori: i titoli dei record citati, il formato di chi legge, i nomi già cercati
    private record Texts(Map<String, String> titles, UserPreference pref, Map<UUID, String> users) {
    }

    private Map<String, ObjectTypeView.Field> fieldsOf(String key) {
        Map<String, ObjectTypeView.Field> fields = new HashMap<>();
        objectTypeRepository.findByKey(key).ifPresent(t -> objectTypeViews.of(t, true).fields().forEach(f -> fields.put(f.key(), f)));
        return fields;
    }

    private String action(String action) {
        String code = "HISTORY_ACTION_" + action.toUpperCase(Locale.ROOT).replace('.', '_');
        String text = text(code);
        return text.equals(code) ? text("HISTORY_ACTION_UPDATE") : text;
    }

    private String text(String code) {
        return messages.text(code, Map.of(), language.current());
    }

    private List<HistoryEntry.Change> changes(AuditLog l, Map<String, ObjectTypeView.Field> fields, Texts texts) {
        List<Map<String, Object>> sides = diffSides(l);
        if (sides.size() < 2) return List.of();
        Map<String, Object> before = sides.get(0), after = sides.get(1);
        Set<String> keys = new TreeSet<>(before.keySet());
        keys.addAll(after.keySet());
        List<HistoryEntry.Change> out = new ArrayList<>();
        for (String k : keys) {
            if (Objects.equals(before.get(k), after.get(k))) continue;
            ObjectTypeView.Field f = fields.get(k);
            if (f == null) {
                columnChange(k, before.get(k), after.get(k), texts.users()).ifPresent(out::add);
                continue;
            }
            // il token del link di accettazione è una chiave: chi legge la scheda non deve trovarlo qui
            if (f.hidden() || Record.PRIVATE_KEYS.contains(k)) continue;
            out.add(new HistoryEntry.Change(f.label(), format(f, before.get(k), texts), format(f, after.get(k), texts)));
        }
        return out;
    }

    // proprietario, titolo e stato sono colonne del record, senza un campo. Gli altri senza sono campi tolti o tecnici, non
    // storia per chi legge la scheda
    private Optional<HistoryEntry.Change> columnChange(String key, Object before, Object after, Map<UUID, String> names) {
        String code = switch (key) {
            case "ownerId" -> "HISTORY_OWNER";
            case "title" -> "HISTORY_TITLE";
            case "status" -> "HISTORY_STATUS";
            default -> null;
        };
        if (code == null) return Optional.empty();
        Function<Object, String> shown = v -> v == null || v.toString().isBlank() ? "-"
                : "ownerId".equals(key) ? userName(UUID.fromString(v.toString()), names) : v.toString();
        return Optional.of(new HistoryEntry.Change(text(code), shown.apply(before), shown.apply(after)));
    }

    private String format(ObjectTypeView.Field f, Object v, Texts texts) {
        if (v == null || v.toString().isBlank()) return "-";
        try {
            return switch (f.type()) {
                case CURRENCY -> fmt.money(new BigDecimal(v.toString()), texts.pref());
                case BOOLEAN -> text(Boolean.parseBoolean(v.toString()) ? "HISTORY_YES" : "HISTORY_NO");
                case RELATION -> {
                    Set<UUID> ids = new LinkedHashSet<>();
                    relationTitleService.collectIds(v, ids);
                    yield String.join(", ", ids.stream().map(id -> texts.titles().getOrDefault(id.toString(), text("HISTORY_NOT_VISIBLE"))).toList());
                }
                case USER -> userName(UUID.fromString(v.toString()), texts.users());
                case SELECT, STATUS -> option(f, v.toString());
                case DATE -> DateTimeFormatter.ofPattern(texts.pref().getDateFormat()).format(LocalDate.parse(v.toString()));
                case DATETIME -> DateTimeFormatter.ofPattern(texts.pref().getDateFormat() + " HH:mm").withZone(ZoneId.of(timezone))
                        .format(Instant.parse(v.toString()));
                default -> v.toString();
            };
        } catch (IllegalArgumentException | DateTimeException e) {
            return v.toString(); // un vecchio valore scritto male si mostra com'è
        }
    }

    private static String option(ObjectTypeView.Field f, String value) {
        return f.options() == null ? value : f.options().stream().filter(o -> value.equals(o.get("value")))
                .map(o -> String.valueOf(o.getOrDefault("label", value))).findFirst().orElse(value);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> diffSides(AuditLog l) {
        if (l.getDiff() == null) return List.of();
        Object b = l.getDiff().get("before"), a = l.getDiff().get("after");
        if (!(b instanceof Map<?, ?>) || !(a instanceof Map<?, ?>)) return List.of();
        return List.of((Map<String, Object>) b, (Map<String, Object>) a);
    }

    private String author(AuditLog l, Map<UUID, String> cache) {
        if (l.getActorId() == null) return text("HISTORY_SYSTEM");
        if ("apikey".equalsIgnoreCase(l.getActorType())) return "API key";
        if ("portal".equalsIgnoreCase(l.getActorType())) return text("HISTORY_CUSTOMER");
        return userName(l.getActorId(), cache);
    }

    private String userName(UUID userId, Map<UUID, String> cache) {
        return cache.computeIfAbsent(userId, id -> userRepository.findById(id)
                .map(u -> u.getName() != null && !u.getName().isBlank() ? u.getName() : u.getEmail()).orElse("-"));
    }
}
