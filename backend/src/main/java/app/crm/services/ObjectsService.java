package app.crm.services;

import app.crm.security.PermAction;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import app.crm.modules.ModuleService;
import app.crm.config.PermissionResourceProvider;
import app.crm.dtos.CreateObjectTypeDto;
import app.crm.dtos.FieldDefDto;
import app.crm.dtos.UpdateObjectTypeDto;
import app.crm.entities.FieldDef;
import app.crm.entities.ObjectType;
import app.crm.exceptions.ApiException;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.FieldDefRepository;
import app.crm.repositories.ObjectTypeRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

// Porting di objects.service.ts: CRUD su ObjectType + FieldDef, più semplice del motore Record.
@Service
@RequiredArgsConstructor
public class ObjectsService {

    // nomi di risorse di permesso e di indirizzi: un tipo con la stessa chiave ne prenderebbe i permessi
    private static final Set<String> RESERVED_KEYS = Set.of("page", "chart", "workflow", "user", "apikey", "time",
            "campaign", "module", "numbering", "activity", "inbox", "payment_due", "accounting", "agent_log", "import", "stock");

    private final ObjectTypeRepository objectTypeRepository;
    private final FieldDefRepository fieldDefRepository;
    private final PageGeneratorService pageGeneratorService;
    private final PermissionDefaultsService permissionDefaults;
    private final ObjectProvider<PermissionResourceProvider> permissionResources;
    private final RequestLanguage language;
    private final EntityManager entityManager;
    private final ModuleService moduleService;
    private final RecordAccessService recordAccess;
    private final RbacService rbacService;

    public List<ObjectType> list() {
        return objectTypeRepository.findAllByOrderBySortOrderAscKeyAsc();
    }

    // solo i tipi accesi. Tutti, anche gli spenti, li chiede chi li configura
    public List<ObjectType> list(Actor actor, boolean all) {
        if (all) {
            recordAccess.authorize(actor, "page", PermAction.READ);
            recordAccess.authorize(actor, "page", PermAction.WRITE);
            return list();
        }
        Predicate<String> visible = visibleTo(actor);
        return list().stream().filter(t -> visible.test(t.getKey()) && moduleService.isTypeEnabled(t.getKey())).toList();
    }

    // un tipo che non si può vedere risponde come uno che non esiste
    public ObjectType get(Actor actor, String key) {
        if (!visibleTo(actor).test(key)) throw notFound(key);
        return objectTypeOrThrow(key);
    }

    // a una persona i tipi su cui il suo ruolo può qualcosa, senza altri permessi: senza la definizione una scheda non ha
    // campi. A una chiave API tutti, ma solo con la lettura su "page"
    private Predicate<String> visibleTo(Actor actor) {
        if (actor.type() == ActorType.USER) return rbacService.all(actor.roleIds()).keySet()::contains;
        recordAccess.authorize(actor, "page", PermAction.READ);
        return key -> true;
    }

    @Transactional
    public ObjectType create(CreateObjectTypeDto dto) {
        if (objectTypeRepository.findByKey(dto.getKey()).isPresent()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OBJECT_KEY_TAKEN", Map.of("key", dto.getKey()));
        }
        if (isReserved(dto.getKey())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OBJECT_KEY_RESERVED", Map.of("key", dto.getKey()));
        }
        ObjectType obj = new ObjectType();
        obj.setKey(dto.getKey());
        obj.setLabel(dto.getLabel());
        obj.setPluralLabel(dto.getPluralLabel());
        obj.setIcon(dto.getIcon());
        obj.setColor(dto.getColor());
        obj.setSortOrder((int) objectTypeRepository.count());
        obj.setOrigin("custom");
        objectTypeRepository.save(obj);

        if (dto.getFields() != null) {
            int order = 0;
            for (FieldDefDto f : dto.getFields()) {
                FieldDef field = buildFieldDef(obj, f, order++);
                fieldDefRepository.save(field);
                // l'istanza obj resta quella nel persistence context per il resto della
                // transazione (identity map): senza questa add, il findByKey successivo
                // ritornerebbe la stessa istanza con fields ancora vuoto
                obj.getFields().add(field);
            }
        }

        pageGeneratorService.generate(obj.getId());
        permissionDefaults.ensure(obj.getKey(), PermissionDefaultsService.Profile.RECORDS);
        return objectTypeOrThrow(obj.getKey());
    }

    @Transactional
    public ObjectType update(String key, UpdateObjectTypeDto dto) {
        ObjectType obj = objectTypeOrThrow(key);
        rename(obj, dto.getLabel(), dto.getPluralLabel());
        if (dto.getIcon() != null) obj.setIcon(dto.getIcon());
        if (dto.getColor() != null) obj.setColor(dto.getColor());
        if (dto.getIsEnabled() != null) obj.setEnabled(dto.getIsEnabled());
        if (dto.getSortOrder() != null) obj.setSortOrder(dto.getSortOrder());
        if (dto.getPublicForm() != null) obj.setPublicForm(dto.getPublicForm());
        objectTypeRepository.save(obj);
        moduleService.refresh();
        return objectTypeOrThrow(key);
    }

    @Transactional
    public void remove(String key) {
        ObjectType obj = objectTypeOrThrow(key);
        if (obj.isSystem()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OBJECT_BUILTIN");
        }
        long records = entityManager.createQuery("select count(r) from Record r where r.objectType = :type", Long.class)
                .setParameter("type", obj).getSingleResult();
        if (records > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "OBJECT_HAS_RECORDS", Map.of("count", records));
        }
        // i grafici stanno in piedi anche senza pagina, il resto non ha più senso
        UUID id = obj.getId();
        entityManager.createQuery("update Chart c set c.page = null where c.page.id in "
                + "(select p.id from Page p where p.objectType.id = :id)").setParameter("id", id).executeUpdate();
        for (String owned : List.of("Page e where e.objectType.id", "FieldDef e where e.objectType.id")) {
            entityManager.createQuery("delete from " + owned + " = :id").setParameter("id", id).executeUpdate();
        }
        for (String owned : List.of("Permission e where e.resource", "SavedView e where e.objectKey",
                "PdfTemplate e where e.objectKey", "DocumentSequence e where e.objectKey")) {
            entityManager.createQuery("delete from " + owned + " = :key").setParameter("key", key).executeUpdate();
        }
        // i campi appena eliminati sono ancora nella sessione
        entityManager.clear();
        obj = objectTypeOrThrow(key);
        objectTypeRepository.delete(obj);
        moduleService.refresh();
    }

    @Transactional
    public ObjectType addField(String key, FieldDefDto dto) {
        assertValidPattern(dto.getPattern());
        ObjectType obj = objectTypeOrThrow(key);
        if (fieldDefRepository.findByObjectType_IdAndKey(obj.getId(), dto.getKey()).isPresent()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FIELD_KEY_TAKEN", Map.of("key", dto.getKey()));
        }
        // in coda: con dei campi eliminati in mezzo il numero di campi non è l'ultima posizione
        int order = obj.getFields().stream().mapToInt(FieldDef::getSortOrder).max().orElse(-1) + 1;
        FieldDef field = buildFieldDef(obj, dto, order);
        fieldDefRepository.save(field);
        obj.getFields().add(field);
        return objectTypeOrThrow(key);
    }

    @Transactional
    public ObjectType updateField(String key, String fieldKey, FieldDefDto dto) {
        assertValidPattern(dto.getPattern());
        ObjectType obj = objectTypeOrThrow(key);
        FieldDef field = fieldOrThrow(obj, fieldKey);
        if (field.isRequired() && !"custom".equals(field.getOrigin()) && changesRules(field, dto)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FIELD_REQUIRED_LOCKED");
        }
        if (dto.getType() != null && dto.getType() != field.getType()) {
            long inUse = recordsWithValue(obj, fieldKey);
            if (inUse > 0) {
                throw new ApiException(HttpStatus.CONFLICT, "FIELD_TYPE_IN_USE", Map.of("count", inUse));
            }
        }
        applyFieldUpdates(field, dto);
        fieldDefRepository.save(field);
        return objectTypeOrThrow(key);
    }

    @Transactional
    public ObjectType removeField(String key, String fieldKey) {
        ObjectType obj = objectTypeOrThrow(key);
        FieldDef field = fieldOrThrow(obj, fieldKey);
        if (field.isRequired()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FIELD_REQUIRED_DELETE");
        }
        fieldDefRepository.delete(field);
        return objectTypeOrThrow(key);
    }

    private boolean isReserved(String key) {
        String wanted = key.toLowerCase(Locale.ROOT);
        return RESERVED_KEYS.contains(wanted)
                || permissionResources.stream().anyMatch(p -> p.resources().containsKey(wanted));
    }

    // il nome che arriva è quello della lingua di chi scrive. label resta il nome di riserva, in italiano: chi lavora in
    // inglese cambia il suo e non quello degli altri
    private void rename(ObjectType obj, String one, String many) {
        Map<String, String> names = obj.getLabels() == null ? null : obj.getLabels().get(language.current());
        if (names != null) {
            Map<String, String> changed = new HashMap<>(names);
            if (one != null) changed.put("one", one);
            if (many != null) changed.put("many", many);
            Map<String, Map<String, String>> labels = new HashMap<>(obj.getLabels());
            labels.put(language.current(), changed);
            obj.setLabels(labels);
            if (!RequestLanguage.DEFAULT.equals(language.current())) return;
        }
        if (one != null) obj.setLabel(one);
        if (many != null) obj.setPluralLabel(many);
    }

    // come sopra per un testo solo: true se va cambiato anche quello di riserva
    private boolean translate(Map<String, String> texts, String text, Consumer<Map<String, String>> save) {
        if (texts == null || !texts.containsKey(language.current())) return true;
        Map<String, String> changed = new HashMap<>(texts);
        changed.put(language.current(), text);
        save.accept(changed);
        return RequestLanguage.DEFAULT.equals(language.current());
    }

    // le opzioni arrivano tutte insieme, con il nome nella lingua di chi scrive
    private List<Map<String, Object>> translateOptions(FieldDef field, List<Map<String, Object>> options) {
        List<Map<String, Object>> before = field.getOptions() == null ? List.of() : field.getOptions();
        return options.stream().map(option -> {
            Map<String, Object> old = before.stream()
                    .filter(o -> Objects.equals(o.get("value"), option.get("value"))).findFirst().orElse(null);
            if (old == null || !(old.get("labels") instanceof Map<?, ?> names)) return option;
            Map<String, String> texts = new HashMap<>();
            names.forEach((lang, text) -> texts.put(String.valueOf(lang), String.valueOf(text)));
            Map<String, Object> changed = new HashMap<>(option);
            if (!translate(texts, String.valueOf(option.get("label")), t -> changed.put("labels", t))) {
                changed.put("label", old.get("label"));
            }
            changed.putIfAbsent("labels", texts);
            return changed;
        }).toList();
    }

    // la scheda rimanda il campo intero: conta solo quello che cambia davvero
    private static boolean changesRules(FieldDef field, FieldDefDto dto) {
        return differs(dto.getType(), field.getType())
                || differs(dto.getRequired(), field.isRequired())
                || differs(dto.getIsUnique(), field.isUnique())
                || differs(dto.getIsReadonly(), field.isReadonly())
                || differs(dto.getIsHidden(), field.isHidden())
                || differs(dto.getMin(), field.getMin())
                || differs(dto.getMax(), field.getMax())
                || differs(dto.getPattern(), field.getPattern())
                || differs(dto.getConfig(), field.getConfig());
    }

    private static boolean differs(Object wanted, Object current) {
        return wanted != null && !wanted.equals(current);
    }

    private long recordsWithValue(ObjectType obj, String fieldKey) {
        return ((Number) entityManager.createNativeQuery("SELECT count(*) FROM record WHERE object_type_id = :type "
                        + "AND coalesce(data ->> :field, '') NOT IN ('', '[]', '{}')")
                .setParameter("type", obj.getId()).setParameter("field", fieldKey).getSingleResult()).longValue();
    }

    private ObjectType objectTypeOrThrow(String key) {
        return objectTypeRepository.findByKey(key)
                .orElseThrow(() -> notFound(key));
    }

    private static ApiException notFound(String key) {
        return new ApiException(HttpStatus.NOT_FOUND, "OBJECT_NOT_FOUND", Map.of("key", key));
    }

    private FieldDef fieldOrThrow(ObjectType obj, String fieldKey) {
        return fieldDefRepository.findByObjectType_IdAndKey(obj.getId(), fieldKey)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FIELD_NOT_FOUND", Map.of("key", fieldKey)));
    }

    private FieldDef buildFieldDef(ObjectType obj, FieldDefDto f, int order) {
        FieldDef field = new FieldDef();
        field.setObjectType(obj);
        field.setOrigin("custom");
        field.setKey(f.getKey());
        field.setLabel(f.getLabel());
        field.setType(f.getType());
        field.setDescription(f.getDescription());
        field.setPlaceholder(f.getPlaceholder());
        field.setRequired(Boolean.TRUE.equals(f.getRequired()));
        field.setUnique(Boolean.TRUE.equals(f.getIsUnique()));
        field.setIndexed(Boolean.TRUE.equals(f.getIsIndexed()));
        field.setReadonly(Boolean.TRUE.equals(f.getIsReadonly()));
        field.setHidden(Boolean.TRUE.equals(f.getIsHidden()));
        field.setFilterable(f.getIsFilterable() == null || f.getIsFilterable());
        field.setSortable(f.getIsSortable() == null || f.getIsSortable());
        field.setShowInList(f.getShowInList() == null || f.getShowInList());
        field.setDefaultValue(f.getDefaultValue());
        field.setMin(f.getMin());
        field.setMax(f.getMax());
        field.setStep(f.getStep());
        field.setPattern(f.getPattern());
        field.setSection(f.getSection());
        field.setWidth(f.getWidth() != null ? f.getWidth() : "full");
        field.setOptions(f.getOptions());
        field.setConfig(f.getConfig());
        field.setIcon(f.getIcon());
        field.setSortOrder(f.getSortOrder() != null ? f.getSortOrder() : order);
        return field;
    }

    // il pattern regex arriva dall'admin via UI: sintassi e lunghezza vanno verificate subito al
    // salvataggio (400 chiaro), non scoperte a runtime alla prima validazione di un record.
    // A runtime resta comunque la guardia SafeRegex (deadline anti-ReDoS) in RecordValidator.
    private void assertValidPattern(String pattern) {
        String error = SafeRegex.validationError(pattern);
        if (error != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FIELD_PATTERN_INVALID", Map.of("reason", error));
        }
    }

    private void applyFieldUpdates(FieldDef field, FieldDefDto dto) {
        if (dto.getLabel() != null && translate(field.getLabels(), dto.getLabel(), field::setLabels)) {
            field.setLabel(dto.getLabel());
        }
        if (dto.getType() != null) field.setType(dto.getType());
        if (dto.getDescription() != null
                && translate(field.getDescriptions(), dto.getDescription(), field::setDescriptions)) {
            field.setDescription(dto.getDescription());
        }
        if (dto.getPlaceholder() != null) field.setPlaceholder(dto.getPlaceholder());
        if (dto.getRequired() != null) field.setRequired(dto.getRequired());
        if (dto.getIsUnique() != null) field.setUnique(dto.getIsUnique());
        if (dto.getIsIndexed() != null) field.setIndexed(dto.getIsIndexed());
        if (dto.getIsReadonly() != null) field.setReadonly(dto.getIsReadonly());
        if (dto.getIsHidden() != null) field.setHidden(dto.getIsHidden());
        if (dto.getIsFilterable() != null) field.setFilterable(dto.getIsFilterable());
        if (dto.getIsSortable() != null) field.setSortable(dto.getIsSortable());
        if (dto.getShowInList() != null) field.setShowInList(dto.getShowInList());
        if (dto.getDefaultValue() != null) field.setDefaultValue(dto.getDefaultValue());
        if (dto.getMin() != null) field.setMin(dto.getMin());
        if (dto.getMax() != null) field.setMax(dto.getMax());
        if (dto.getStep() != null) field.setStep(dto.getStep());
        if (dto.getPattern() != null) field.setPattern(dto.getPattern());
        if (dto.getSection() != null) field.setSection(dto.getSection());
        if (dto.getWidth() != null) field.setWidth(dto.getWidth());
        if (dto.getOptions() != null) field.setOptions(translateOptions(field, dto.getOptions()));
        if (dto.getConfig() != null) field.setConfig(dto.getConfig());
        if (dto.getSortOrder() != null) field.setSortOrder(dto.getSortOrder());
        if (dto.getIcon() != null) field.setIcon(dto.getIcon());
    }
}
