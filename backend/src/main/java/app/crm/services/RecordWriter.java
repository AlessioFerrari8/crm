package app.crm.services;

import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.entities.RecordLink;
import app.crm.events.RecordCreatedEvent;
import app.crm.events.RecordDeletedEvent;
import app.crm.events.RecordUpdatedEvent;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.RecordValidationException;
import app.crm.repositories.RecordLinkRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

// L'unica strada per salvare un record: validazione, numero, blocchi, hook, collegamenti, storico ed eventi sono gli stessi
// chiunque scriva. I permessi li ha già controllati chi chiama. I record da modificare vanno letti nella stessa transazione
@Service
@RequiredArgsConstructor
@Transactional
public class RecordWriter {

    // un documento appena nato non ha righe: i totali che porta (l'importazione dell'anno scorso) sono gli unici che ha. Alla
    // prima riga salvata li ricalcola DocumentLineService
    private static final Map<String, Set<String>> IMPORTED_TOTALS = Map.of(
            "quote", Set.of("subtotal", "vatTotal", "total"), "invoice", Set.of("subtotal", "vatTotal", "total"));

    private final EntityManager entityManager;
    private final RecordRepository recordRepository;
    private final RecordLinkRepository recordLinkRepository;
    private final RecordValidator recordValidator;
    private final RecordQueryService recordQueryService;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;
    private final DocumentNumberService documentNumberService;
    private final DocumentLockGuard documentLockGuard;
    private final RecordAccessService recordAccess;
    // chiesti al momento dell'uso: un hook può a sua volta scrivere record con questa classe
    private final ObjectProvider<RecordHook> hooks;

    public Record create(Actor actor, ObjectType type, Map<String, Object> data, WriteOptions options) {
        Map<String, Object> sent = new LinkedHashMap<>(data);
        applyStatus(type, options.status(), null, sent);
        if (options.origin().fromOutside()) {
            keepReadonly(type, sent, Map.of(), IMPORTED_TOTALS.getOrDefault(type.getKey(), Set.of()));
        }
        Map<String, Object> valid = recordValidator.validate(type.getFields(), sent);
        InvoiceAmount.align(type, valid);

        Record record = new Record();
        record.setObjectType(type);
        record.setOwnerId(options.ownerId() != null ? options.ownerId() : actor.type() == ActorType.USER ? actor.id() : null);

        Batch batch = new Batch(actor, type, options, List.of());
        RecordChange change = new RecordChange(actor, type, record, Map.of(), null, valid, new LinkedHashSet<>(valid.keySet()),
                true, options.origin());
        assertUnique(change);
        batch.assertRelations(change);
        batch.intercept(change);
        batch.hooks.forEach(h -> h.beforeSave(change));
        // prima del titolo: quello di un preventivo è il suo numero
        assignNumber(type, valid);

        record.setTitle(options.title() != null ? options.title() : recordValidator.deriveTitle(type.getFields(), valid));
        record.setStatus(recordValidator.deriveStatus(type.getFields(), valid));
        record.setData(valid);
        recordRepository.save(record);
        recordChangedKeys(change, Set.of());
        batch.syncLinks(record);

        auditService.log(actor, "create", type.getKey(), record.getId().toString(), null, options.ip());
        batch.hooks.forEach(h -> h.afterSave(change));
        events.publishEvent(new RecordCreatedEvent(type.getKey(), record, options.origin(), options.workflows(), options.chain()));
        return record;
    }

    // nessun altro può scrivere questi record fino alla fine della transazione, e quello che ha salvato dopo la lettura di chi
    // chiama si vede. Serve prima di decidere in base a quello che c'è scritto; update e delete lo fanno da soli
    public void lock(List<Record> records) {
        List<Record> live = records.stream().filter(r -> !r.isDeleted()).toList();
        refresh(records);
        if (live.stream().anyMatch(Record::isDeleted)) throw new ApiException(HttpStatus.NOT_FOUND, "RECORD_NOT_FOUND");
    }

    private void refresh(List<Record> records) {
        recordRepository.lockAll(records.stream().map(Record::getId).toList());
        records.forEach(entityManager::refresh);
    }

    public Record update(Actor actor, Record record, Map<String, Object> patch, WriteOptions options) {
        updateAll(actor, List.of(record), patch, options);
        return record;
    }

    // la stessa modifica su più record dello stesso tipo: un giro completo per ognuno, letture in comune fatte una volta
    public void updateAll(Actor actor, List<Record> records, Map<String, Object> patch, WriteOptions options) {
        if (records.isEmpty()) return;
        lock(records);
        Batch batch = new Batch(actor, records.getFirst().getObjectType(), options, records);
        // gli eventi in fondo: se un record viene rifiutato non parte niente nemmeno per quelli prima
        List<RecordUpdatedEvent> updated = new ArrayList<>();
        for (Record record : records) update(batch, record, patch).ifPresent(updated::add);
        updated.forEach(events::publishEvent);
    }

    private Optional<RecordUpdatedEvent> update(Batch batch, Record record, Map<String, Object> patch) {
        ObjectType type = batch.type;
        WriteOptions options = batch.options;
        Map<String, Object> before = record.getData() != null ? record.getData() : Map.of();
        String beforeStatus = record.getStatus();
        UUID beforeOwner = record.getOwnerId();
        String beforeTitle = record.getTitle();

        Map<String, Object> sent = new LinkedHashMap<>(patch);
        applyStatus(type, options.status(), beforeStatus, sent);
        boolean fromOutside = options.origin().fromOutside();
        Map<String, Object> data = fromOutside ? validated(type, before, sent) : patched(type, before, sent);
        InvoiceAmount.align(type, data);

        Set<String> aside = new LinkedHashSet<>();
        if (options.ownerId() != null && !options.ownerId().equals(beforeOwner)) aside.add("ownerId");
        if (options.title() != null && !options.title().equals(beforeTitle)) aside.add("title");
        if (options.status() != null && !options.status().equals(beforeStatus) && RecordStatus.field(type.getFields()).isEmpty()) {
            aside.add("status");
        }
        RecordChange change = new RecordChange(batch.actor, type, record, before, beforeStatus, data, new LinkedHashSet<>(),
                false, options.origin());
        recordChangedKeys(change, aside);
        assertUnique(change);
        batch.assertRelations(change);
        batch.intercept(change);
        aside.retainAll(change.changedKeys());

        // quello che la validazione ha completato da sola (un campo diventato obbligatorio, l'importo ricavato dal totale) non
        // l'ha chiesto nessuno: non deve impedire di scrivere una nota
        Set<String> requested = new HashSet<>(change.changedKeys());
        requested.removeIf(key -> !sent.containsKey(key) && !aside.contains(key));
        documentLockGuard.assertEditable(batch.locks, record, requested, options.origin());
        batch.hooks.forEach(h -> h.beforeSave(change));

        record.setTitle(options.title() != null ? options.title() : titleAfter(type, before, data, beforeTitle, fromOutside));
        record.setStatus(statusAfter(type, data, beforeStatus, options.status()));
        if (aside.contains("ownerId")) record.setOwnerId(options.ownerId());
        record.setData(data);
        recordRepository.save(record);
        recordChangedKeys(change, aside);
        batch.syncLinks(record);

        // rimandare indietro gli stessi valori non è una modifica
        if (!change.changedKeys().isEmpty()) {
            auditService.log(batch.actor, "update", type.getKey(), record.getId().toString(), Map.of(
                    "before", side(change.changedKeys(), aside, before, beforeOwner, beforeTitle, beforeStatus),
                    "after", side(change.changedKeys(), aside, data, record.getOwnerId(), record.getTitle(), record.getStatus())),
                    options.ip());
        }
        batch.hooks.forEach(h -> h.afterSave(change));
        if (change.changedKeys().isEmpty()) return Optional.empty();
        return Optional.of(new RecordUpdatedEvent(type.getKey(), record, before, beforeStatus, data, record.getStatus(),
                options.origin(), options.workflows(), options.chain()));
    }

    public void delete(Actor actor, Record record, WriteOptions options) {
        deleteAll(actor, List.of(record), options);
    }

    public void deleteAll(Actor actor, List<Record> asked, WriteOptions options) {
        if (asked.isEmpty()) return;
        refresh(asked);
        // già nel cestino per mano di un altro
        List<Record> records = asked.stream().filter(r -> !r.isDeleted()).toList();
        if (records.isEmpty()) return;
        Map<UUID, List<DocumentLockRule.Lock>> locks = documentLockGuard.locks(records);
        records.forEach(r -> documentLockGuard.assertUnlocked(locks, r));
        String key = records.getFirst().getObjectType().getKey();
        List<RecordHook> own = hooksOf(key);
        for (Record record : records) {
            own.forEach(h -> h.beforeDelete(record));
            record.setDeleted(true);
            recordRepository.save(record);
            auditService.log(actor, "delete", key, record.getId().toString(), null, options.ip());
            own.forEach(h -> h.afterDelete(record));
        }
        records.forEach(r -> events.publishEvent(
                new RecordDeletedEvent(key, r, options.origin(), options.workflows(), options.chain())));
    }

    // ogni riferimento a from diventa un riferimento a to, che è la stessa persona o azienda sotto un altro id. Non è una
    // modifica del contenuto: niente eventi, validazione né blocchi, o una fattura trasmessa impedirebbe di unire due schede del cliente
    public void replaceReferences(Actor actor, UUID from, UUID to, String ip) {
        List<Record> citing = recordRepository.findAllReferencing(from.toString());
        refresh(citing);
        for (Record record : citing) {
            Map<String, Object> before = record.getData();
            Map<String, Object> data = new LinkedHashMap<>(before);
            data.replaceAll((key, value) -> {
                if (from.toString().equals(value)) return to.toString();
                // una relazione multipla; to poteva già essere nella lista
                if (value instanceof List<?> list) {
                    return list.stream().map(v -> from.toString().equals(v) ? to.toString() : v).distinct().toList();
                }
                return value;
            });
            Set<String> changed = new LinkedHashSet<>(data.keySet());
            changed.removeIf(key -> Objects.equals(before.get(key), data.get(key)));
            // l'id compariva dentro un testo, non come riferimento
            if (changed.isEmpty()) continue;
            record.setData(data);
            recordRepository.save(record);
            auditService.log(actor, "update", record.getObjectType().getKey(), record.getId().toString(), Map.of(
                    "before", side(changed, Set.of(), before, null, null, null),
                    "after", side(changed, Set.of(), data, null, null, null)), ip);
        }
    }

    // nessun evento: ripristinare non è creare, le automazioni "record.created" non devono riscattare
    public Record restore(Actor actor, Record record, WriteOptions options) {
        lock(List.of(record));
        String key = record.getObjectType().getKey();
        record.setDeleted(false);
        recordRepository.save(record);
        auditService.log(actor, "restore", key, record.getId().toString(), null, options.ip());
        hooksOf(key).forEach(h -> h.afterRestore(record));
        return record;
    }

    private List<RecordHook> hooksOf(String objectKey) {
        return hooks.orderedStream().filter(h -> h.supports(objectKey)).toList();
    }

    // il numero scritto a mano vince: capita di dover inserire un documento vecchio con il suo numero originale. Quello della
    // fattura si prende nella stessa transazione: se il salvataggio fallisce torna indietro anche il contatore, senza buchi
    private void assignNumber(ObjectType type, Map<String, Object> data) {
        String field = type.getNumberingField();
        if (field == null || data.get(field) != null) return;
        String number = "invoice".equals(type.getKey()) ? documentNumberService.nextGapless(type) : documentNumberService.next(type);
        if (number != null) data.put(field, number);
    }

    // rende effettivo FieldDef.isUnique: nessun altro record non cancellato dello stesso tipo può avere lo stesso valore.
    // Confronto testuale (vedi RecordQueryService.hasDuplicateValue); i vuoti non contano, e un valore che non cambia nemmeno
    private void assertUnique(RecordChange change) {
        for (FieldDef f : change.type().getFields()) {
            Object value = change.data().get(f.getKey());
            if (!f.isUnique() || !change.changedKeys().contains(f.getKey()) || value == null || value.toString().isBlank()) continue;
            if (recordQueryService.hasDuplicateValue(change.type().getId(), f.getKey(), String.valueOf(value), change.record().getId())) {
                throw new RecordValidationException("FIELD_VALUE_TAKEN", f);
            }
        }
    }

    private void recordChangedKeys(RecordChange change, Set<String> aside) {
        change.changedKeys().clear();
        for (FieldDef f : change.type().getFields()) {
            if (!recordValidator.sameValue(f, change.beforeData().get(f.getKey()), change.data().get(f.getKey()))) {
                change.changedKeys().add(f.getKey());
            }
        }
        change.changedKeys().addAll(aside);
    }

    // chi scrive da fuori manda la scheda intera e la vede tutta: si controlla tutta
    private Map<String, Object> validated(ObjectType type, Map<String, Object> before, Map<String, Object> sent) {
        Map<String, Object> merged = new LinkedHashMap<>(before);
        merged.putAll(sent);
        keepReadonly(type, merged, before, Set.of());
        return recordValidator.validate(type.getFields(), merged, false);
    }

    // il programma tocca solo i campi che manda: un vecchio valore che oggi non passerebbe più non deve impedire a un cliente
    // di accettare il preventivo, o a un ticket di riaprirsi
    private Map<String, Object> patched(ObjectType type, Map<String, Object> before, Map<String, Object> sent) {
        List<FieldDef> fields = type.getFields().stream().filter(f -> sent.containsKey(f.getKey())).toList();
        Map<String, Object> data = new LinkedHashMap<>(before);
        fields.forEach(f -> data.remove(f.getKey()));
        data.putAll(recordValidator.validate(fields, sent, false));
        return data;
    }

    // e non rinomina un record che ha un titolo suo, se quello che ha scritto non c'entra col titolo
    private String titleAfter(ObjectType type, Map<String, Object> before, Map<String, Object> data, String beforeTitle,
                              boolean fromOutside) {
        String derived = recordValidator.deriveTitle(type.getFields(), data);
        boolean keep = !fromOutside && beforeTitle != null
                && derived.equals(recordValidator.deriveTitle(type.getFields(), before));
        return keep ? beforeTitle : derived;
    }

    // la colonna segue data anche quando lo stato arriva a parte. Resta quella che era se il tipo non ha un campo di stato, o se
    // viene rimandato indietro uno stato che data non conosce
    private String statusAfter(ObjectType type, Map<String, Object> data, String before, String requested) {
        String derived = recordValidator.deriveStatus(type.getFields(), data);
        if (derived != null) return derived;
        if (RecordStatus.field(type.getFields()).isEmpty()) return requested != null ? requested : before;
        return Objects.equals(requested, before) ? before : null;
    }

    private static Map<String, Object> side(Set<String> keys, Set<String> aside, Map<String, Object> data, UUID ownerId,
                                            String title, String status) {
        Map<String, Object> side = new LinkedHashMap<>();
        for (String key : keys) {
            side.put(key, !aside.contains(key) ? data.get(key) : switch (key) {
                case "ownerId" -> ownerId;
                case "title" -> title;
                default -> status;
            });
        }
        return side;
    }

    // i campi di sola lettura li scrive solo il programma. Un valore mandato da fuori si ignora, senza errore: le schede
    // rimandano il record intero, compresi i campi che mostrano soltanto. Resta scrivibile solo un campo obbligatorio ancora
    // vuoto: senza un primo valore il record non si potrebbe nemmeno salvare
    private static void keepReadonly(ObjectType type, Map<String, Object> incoming, Map<String, Object> current,
                                     Set<String> writable) {
        for (FieldDef f : type.getFields()) {
            Object now = current.get(f.getKey());
            if (!f.isReadonly() || writable.contains(f.getKey()) || (now == null && f.isRequired())) continue;
            if (now != null) incoming.put(f.getKey(), now);
            else incoming.remove(f.getKey());
        }
    }

    // lo stato mandato a parte è la scorciatoia per il campo di stato del tipo: passa da data, quindi dalle opzioni ammesse e
    // dalla sola lettura
    private static void applyStatus(ObjectType type, String requested, String current, Map<String, Object> data) {
        if (requested == null) return;
        RecordStatus.field(type.getFields()).ifPresent(f -> {
            boolean known = f.getOptions() == null || f.getOptions().isEmpty()
                    || f.getOptions().stream().anyMatch(o -> requested.equals(String.valueOf(o.get("value"))));
            // rimandare indietro lo stato che il record ha già non è un errore, anche se il tipo non lo prevede più
            if (known || !requested.equals(current)) data.put(f.getKey(), requested);
        });
    }

    private static List<UUID> ids(Object value) {
        if (value == null) return List.of();
        List<?> raw = value instanceof List<?> list ? list : List.of(value);
        return raw.stream().map(String::valueOf).map(RecordWriter::uuid).filter(Objects::nonNull).distinct().toList();
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null; // valore non UUID in data
        }
    }

    // quello che serve a tutti i record di una scrittura, letto una volta sola
    private final class Batch {

        private final Actor actor;
        private final ObjectType type;
        private final WriteOptions options;
        private final List<RecordHook> hooks;
        private final List<FieldDef> relations;
        private final Map<UUID, List<DocumentLockRule.Lock>> locks;
        private final Map<UUID, List<RecordLink>> links;
        private final Predicate<Record> reachable;
        private final Map<UUID, Optional<Record>> targets = new HashMap<>();

        private Batch(Actor actor, ObjectType type, WriteOptions options, List<Record> existing) {
            this.actor = actor;
            this.type = type;
            this.options = options;
            this.hooks = hooksOf(type.getKey());
            this.relations = type.getFields().stream().filter(f -> f.getType() == FieldType.RELATION).toList();
            this.locks = documentLockGuard.locks(existing);
            this.links = relations.isEmpty() || existing.isEmpty() ? Map.of()
                    : recordLinkRepository.findBySource_IdIn(existing.stream().map(Record::getId).toList()).stream()
                    .collect(Collectors.groupingBy(l -> l.getSource().getId()));
            this.reachable = options.origin().fromOutside() ? recordAccess.readable(actor) : r -> true;
        }

        // target inesistente o cestinato = vuoto
        private Optional<Record> target(UUID id) {
            return targets.computeIfAbsent(id, recordRepository::findByIdAndIsDeletedFalse);
        }

        private void intercept(RecordChange change) {
            Set<String> asked = new HashSet<>(change.changedKeys());
            hooks.forEach(h -> h.intercept(change));
            asked.removeAll(change.changedKeys());
            for (String key : asked) {
                Object now = change.beforeData().get(key);
                if (now != null) change.data().put(key, now);
                else change.data().remove(key);
            }
        }

        // un collegamento aggiunto deve puntare a un record che esiste, del tipo dichiarato nel campo e, per chi scrive da
        // fuori, leggibile: il dettaglio mostra il record collegato, quindi bastava scrivere un id per leggerlo. Un solo
        // messaggio per tutti i casi, altrimenti si potrebbe chiedere quali id esistono. Quelli che c'erano già non si
        // ricontrollano: chi non vede l'azienda deve comunque poter correggere il telefono del contatto
        private void assertRelations(RecordChange change) {
            for (FieldDef f : relations) {
                List<UUID> known = ids(change.beforeData().get(f.getKey()));
                for (UUID id : ids(change.data().get(f.getKey()))) {
                    if (known.contains(id)) continue;
                    target(id).filter(t -> RelationsService.acceptsTarget(f, t)).filter(reachable)
                            .orElseThrow(() -> new RecordValidationException("FIELD_VALUE_NO_RECORD", f));
                }
            }
        }

        // record_link segue i campi RELATION
        private void syncLinks(Record record) {
            for (FieldDef f : relations) {
                String relationKey = type.getKey() + "." + f.getKey();
                List<UUID> wanted = ids(record.getData().get(f.getKey()));
                Set<UUID> present = new HashSet<>();
                for (RecordLink link : links.getOrDefault(record.getId(), List.of())) {
                    if (!relationKey.equals(link.getRelationKey())) continue;
                    if (wanted.contains(link.getTarget().getId())) present.add(link.getTarget().getId());
                    else recordLinkRepository.delete(link);
                }
                wanted.stream().filter(id -> !present.contains(id)).forEach(id -> target(id).ifPresent(target -> {
                    RecordLink link = new RecordLink();
                    link.setSource(record);
                    link.setTarget(target);
                    link.setRelationKey(relationKey);
                    recordLinkRepository.save(link);
                }));
            }
        }
    }
}
