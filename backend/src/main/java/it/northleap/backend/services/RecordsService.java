package it.northleap.backend.services;

import it.northleap.backend.dtos.BulkAction;
import it.northleap.backend.dtos.BulkRecordsRequest;
import it.northleap.backend.dtos.BulkResult;
import it.northleap.backend.dtos.QueryRecordsDto;
import it.northleap.backend.dtos.RecordDetailResponse;
import it.northleap.backend.dtos.RecordQueryResponse;
import it.northleap.backend.dtos.UpsertRecordDto;
import it.northleap.backend.entities.*;
import it.northleap.backend.entities.Record;
import it.northleap.backend.events.RecordCreatedEvent;
import it.northleap.backend.events.RecordDeletedEvent;
import it.northleap.backend.events.RecordUpdatedEvent;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.exceptions.RbacDeniedException;
import it.northleap.backend.exceptions.RecordValidationException;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.repositories.RecordLinkRepository;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import it.northleap.backend.security.PermAction;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Predicate;

// Porting di records.service.ts: CRUD generico su Record, qualunque sia l'ObjectType. L'RBAC qui
// NON passa da @RequirePerm (la risorsa è il {key} dinamico, non noto a tempo di annotazione) —
// si chiama RbacService.resolve(...) direttamente, come authorize() nell'originale.
@Service
@RequiredArgsConstructor
public class RecordsService {

    private static final Logger log = LoggerFactory.getLogger(RecordsService.class);

    // tetto di id accettati da bulk(): oltre questo il resto viene scartato e contato in skipped
    private static final int MAX_BULK_IDS = 500;

    // un documento appena nato non ha righe: i totali che porta (l'importazione dell'anno scorso) sono gli unici che ha. Alla
    // prima riga salvata li ricalcola DocumentLineService
    private static final Map<String, Set<String>> IMPORTED_TOTALS = Map.of(
            "quote", Set.of("subtotal", "vatTotal", "total"), "invoice", Set.of("subtotal", "vatTotal", "total"));

    private final ObjectTypeRepository objectTypeRepository;
    private final RecordRepository recordRepository;
    private final RecordLinkRepository recordLinkRepository;
    private final RecordValidator recordValidator;
    private final RecordQueryService recordQueryService;
    private final RbacService rbacService;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;
    private final DocumentNumberService documentNumberService;
    private final RelationTitleService relationTitleService;
    private final DocumentLockGuard documentLockGuard;
    private final RecordAccessService recordAccess;
    private final ObjectTypeViews objectTypeViews;

    public RecordQueryResponse query(Actor actor, String key, QueryRecordsDto q) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.READ);
        ObjectType obj = objectOrThrow(key);

        RecordQueryService.QueryResult result = recordQueryService.query(obj, q, scope,
                RecordAccessService.ownerFilter(actor, scope));
        return new RecordQueryResponse(result.items(), result.total(), result.page(), result.pageSize(),
                result.total() > 0 ? objectTypeViews.of(obj, true) : objectTypeViews.of(obj),
                relationTitleService.titlesFor(obj, result.items()));
    }

    public RecordDetailResponse findOne(Actor actor, String key, UUID id) {
        ObjectType obj = objectOrThrow(key);
        PermScope scope = recordAccess.authorize(actor, key, PermAction.READ);
        Record record = recordRepository.findByIdAndIsDeletedFalse(id)
                .filter(r -> r.getObjectType().getId().equals(obj.getId()))
                .filter(r -> RecordAccessService.inScope(actor, scope, r))
                .orElseThrow(() -> new NotFoundException("Record non trovato"));
        // i link verso/da record cestinati restano a DB ma non si mostrano (vedi RecordLinkRepository), e nemmeno quelli
        // verso record che chi chiede non potrebbe aprire: la risposta li porta per intero
        Predicate<Record> readable = recordAccess.readable(actor);
        List<RecordLink> outgoing = recordLinkRepository.findBySource_IdAndTarget_IsDeletedFalse(id).stream()
                .filter(l -> readable.test(l.getTarget())).toList();
        List<RecordLink> incoming = recordLinkRepository.findByTarget_IdAndSource_IsDeletedFalse(id).stream()
                .filter(l -> readable.test(l.getSource())).toList();
        return new RecordDetailResponse(record, outgoing, incoming, relationTitleService.titlesFor(obj, List.of(record)),
                objectTypeViews.of(obj, true));
    }

    @Transactional
    public Record create(Actor actor, String key, UpsertRecordDto dto, String ip) {
        return create(actor, key, dto, ip, false);
    }

    // per chi scrive da dentro il CRM (posta in arrivo, calendario collegato): può valorizzare anche i campi di sola
    // lettura, che servono proprio a mostrare quello che arriva da lì
    @Transactional
    public Record createInternal(Actor actor, String key, UpsertRecordDto dto, String ip) {
        return create(actor, key, dto, ip, true);
    }

    private Record create(Actor actor, String key, UpsertRecordDto dto, String ip, boolean internal) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        ObjectType obj = objectOrThrow(key);
        Map<String, Object> sent = new LinkedHashMap<>(dto.getData());
        applyStatus(obj, dto.getStatus(), null, sent);
        if (!internal) keepReadonly(obj, sent, Map.of(), IMPORTED_TOTALS.getOrDefault(key, Set.of()));
        Map<String, Object> data = recordValidator.validate(obj.getFields(), sent);
        InvoiceAmount.align(obj, data);
        assertUniqueConstraints(obj, data, null);
        assertRelations(actor, obj, data, Map.of());

        // numerazione automatica: solo se il tipo la prevede e il campo è vuoto (se l'utente
        // ha scritto un numero a mano, quello vince: capita di dover inserire un documento vecchio
        // con il suo numero originale).
        // Va PRIMA di deriveTitle: "number" è una delle TITLE_KEYS, e per un preventivo il
        // titolo si deriva proprio dal numero - se lo generassimo dopo, il titolo nascerebbe
        // da un fallback
        String numberField = obj.getNumberingField();
        if (numberField != null && data.get(numberField) == null) {
            // fattura: il numero si prende nella stessa transazione del salvataggio, se il salvataggio fallisce
            // torna indietro anche il contatore e non resta un buco
            String generated = "invoice".equals(key)
                    ? documentNumberService.nextGapless(obj)
                    : documentNumberService.next(obj);
            if (generated != null) {
                data.put(numberField, generated);
            }
        }

        Record record = new Record();
        record.setObjectType(obj);
        record.setTitle(dto.getTitle() != null ? dto.getTitle() : recordValidator.deriveTitle(obj.getFields(), data));
        record.setStatus(recordValidator.deriveStatus(obj.getFields(), data));
        record.setOwnerId(resolveOwnerId(actor, scope, dto.getOwnerId(), null));
        record.setData(data);

        recordRepository.save(record);
        syncRelationLinks(obj, record, data);

        auditService.log(actor, "create", key, record.getId().toString(), null, ip);
        events.publishEvent(new RecordCreatedEvent(key, record));
        return record;
    }

    @Transactional
    public Record update(Actor actor, String key, UUID id, UpsertRecordDto dto, String ip) {
        return update(actor, key, id, dto, ip, false);
    }

    // vedi createInternal
    @Transactional
    public Record updateInternal(Actor actor, String key, UUID id, UpsertRecordDto dto, String ip) {
        return update(actor, key, id, dto, ip, true);
    }

    private Record update(Actor actor, String key, UUID id, UpsertRecordDto dto, String ip, boolean internal) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        ObjectType obj = objectOrThrow(key);
        Record existing = recordRepository.findByIdAndIsDeletedFalse(id)
                .filter(r -> r.getObjectType().getId().equals(obj.getId()))
                .orElseThrow(() -> new NotFoundException("Record non trovato"));

        assertOwnership(scope, actor, existing, "Puoi modificare solo i tuoi record");
        documentLockGuard.assertEditable(key, id);

        Map<String, Object> merged = new LinkedHashMap<>(existing.getData());
        merged.putAll(dto.getData());
        applyStatus(obj, dto.getStatus(), existing.getStatus(), merged);
        if (!internal) keepReadonly(obj, merged, existing.getData(), Set.of());
        Map<String, Object> data = recordValidator.validate(obj.getFields(), merged, false);
        InvoiceAmount.align(obj, data);
        assertUniqueConstraints(obj, data, existing.getId());
        assertRelations(actor, obj, data, existing.getData());

        Map<String, Object> before = existing.getData();
        String beforeStatus = existing.getStatus();
        existing.setTitle(dto.getTitle() != null ? dto.getTitle() : recordValidator.deriveTitle(obj.getFields(), data));
        // la colonna segue data anche quando lo stato arriva nel body. Resta quella che era solo se il tipo non ha un campo di
        // stato, o se viene rimandato indietro uno stato che data non conosce
        String derived = recordValidator.deriveStatus(obj.getFields(), data);
        boolean columnOnly = RecordStatus.field(obj.getFields()).isEmpty() || Objects.equals(dto.getStatus(), beforeStatus);
        existing.setStatus(derived == null && columnOnly ? dto.getStatus() : derived);
        existing.setOwnerId(resolveOwnerId(actor, scope, dto.getOwnerId(), existing.getOwnerId()));
        existing.setData(data);
        recordRepository.save(existing);
        syncRelationLinks(obj, existing, data);

        auditService.log(actor, "update", key, id.toString(), Map.of("before", before, "after", data), ip);
        events.publishEvent(new RecordUpdatedEvent(key, existing, before, beforeStatus));
        return existing;
    }

    @Transactional
    public void remove(Actor actor, String key, UUID id, String ip) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        ObjectType obj = objectOrThrow(key);
        Record existing = recordRepository.findByIdAndIsDeletedFalse(id)
                .filter(r -> r.getObjectType().getId().equals(obj.getId()))
                .orElseThrow(() -> new NotFoundException("Record non trovato"));

        // stessa enforcement OWN-scope di update()/bulk(): senza questo un attore con WRITE in
        // scope OWN poteva cancellare (soft-delete) record altrui — lo scope qui veniva ignorato
        assertOwnership(scope, actor, existing, "Puoi eliminare solo i tuoi record");
        documentLockGuard.assertEditable(key, id);

        existing.setDeleted(true);
        recordRepository.save(existing);

        auditService.log(actor, "delete", key, id.toString(), null, ip);
        events.publishEvent(new RecordDeletedEvent(key, existing));
    }

    @Transactional
    public BulkResult bulk(Actor actor, String key, BulkRecordsRequest req, String ip) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        ObjectType obj = objectOrThrow(key);
        // tetto anti-abuso: oltre 500 id il resto viene scartato. Il numero scartato torna nella
        // risposta (BulkResult.skipped) invece di sparire, altrimenti chi chiama con 600 id vede
        // "affected: 500" e non ha modo di capire che ne mancano 100.
        int skipped = Math.max(0, req.getIds().size() - MAX_BULK_IDS);
        List<UUID> ids = skipped > 0 ? req.getIds().subList(0, MAX_BULK_IDS) : req.getIds();
        if (skipped > 0) {
            log.warn("bulk su '{}': ricevuti {} id, tetto {} - {} scartati", key, req.getIds().size(),
                    MAX_BULK_IDS, skipped);
        }
        UUID ownerId = RecordAccessService.ownerFilter(actor, scope);

        List<Record> records = ownerId != null
                ? recordRepository.findByIdInAndObjectType_IdAndOwnerIdAndIsDeletedFalse(ids, obj.getId(), ownerId)
                : recordRepository.findByIdInAndObjectType_IdAndIsDeletedFalse(ids, obj.getId());

        // anche in bulk: una sola fattura trasmessa blocca tutta l'operazione, meglio di un "fatto" parziale
        records.forEach(r -> documentLockGuard.assertEditable(key, r.getId()));

        if (req.getAction() == BulkAction.DELETE) {
            records.forEach(r -> r.setDeleted(true));
            recordRepository.saveAll(records);
            auditService.log(actor, "bulk_delete", key, null, Map.of("ids", ids), ip);
            return new BulkResult(records.size(), skipped);
        }

        int affected = 0;
        for (Record r : records) {
            Map<String, Object> merged = new LinkedHashMap<>(r.getData());
            if (req.getSet() != null) {
                merged.putAll(req.getSet());
            }
            keepReadonly(obj, merged, r.getData(), Set.of());
            Map<String, Object> data = recordValidator.validate(obj.getFields(), merged, false);
            InvoiceAmount.align(obj, data);
            // anche in bulk: impostare un campo unico allo stesso valore su piu' record deve
            // fallire dal secondo in poi, non creare duplicati in silenzio
            assertUniqueConstraints(obj, data, r.getId());
            assertRelations(actor, obj, data, r.getData());
            r.setData(data);
            r.setTitle(recordValidator.deriveTitle(obj.getFields(), data));
            r.setStatus(recordValidator.deriveStatus(obj.getFields(), data));
            recordRepository.save(r);
            affected++;
        }
        auditService.log(actor, "bulk_update", key, null,
                Map.of("ids", records.stream().map(r -> r.getId().toString()).toList(), "set", req.getSet() != null ? req.getSet() : Map.of()), ip);
        return new BulkResult(affected, skipped);
    }

    // cestino: gli ultimi 50 record soft-deleted del tipo (sotto scope OWN solo i propri)
    public List<Record> trash(Actor actor, String key) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.READ);
        ObjectType obj = objectOrThrow(key);
        UUID ownerId = RecordAccessService.ownerFilter(actor, scope);
        if (ownerId != null) {
            return recordRepository.findTop50ByObjectType_IdAndOwnerIdAndIsDeletedTrueOrderByUpdatedAtDesc(
                    obj.getId(), ownerId);
        }
        return recordRepository.findTop50ByObjectType_IdAndIsDeletedTrueOrderByUpdatedAtDesc(obj.getId());
    }

    // ripristino dal cestino: inverso del soft-delete di remove(). Nessun evento pubblicato:
    // ripristinare non è creare (i workflow "record.created" non devono riscattare)
    @Transactional
    public Record restore(Actor actor, String key, UUID id, String ip) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        ObjectType obj = objectOrThrow(key);
        Record record = recordRepository.findById(id)
                .filter(Record::isDeleted)
                .filter(r -> r.getObjectType().getId().equals(obj.getId()))
                .orElseThrow(() -> new NotFoundException("Record non trovato nel cestino"));

        assertOwnership(scope, actor, record, "Puoi ripristinare solo i tuoi record");

        record.setDeleted(false);
        recordRepository.save(record);
        auditService.log(actor, "restore", key, id.toString(), null, ip);
        return record;
    }

    // full-text sul jsonb. I permessi si risolvono prima e vanno dentro la query: filtrare dopo un limit restituirebbe
    // meno risultati di quelli che ci sono, e una ricerca che ignora lo scope è un buco
    public List<Record> globalSearch(Actor actor, String q) {
        if (q == null || q.strip().length() < 2) {
            return List.of();
        }

        List<UUID> all = new ArrayList<>();
        List<UUID> own = new ArrayList<>();
        for (ObjectType t : objectTypeRepository.findAll()) {
            RbacService.Resolution res = rbacService.resolve(actor.roleIds(), t.getKey(), PermAction.READ);
            if (!res.allowed()) continue;
            // sotto scope OWN la ricerca non deve esporre i titoli dei record altrui, nemmeno a una API key
            if (res.scope() == PermScope.OWN) own.add(t.getId());
            else all.add(t.getId());
        }

        if (all.isEmpty() && own.isEmpty()) return List.of();
        // in () vuoto è un errore di sintassi in SQL: un UUID che non esiste tiene la lista non vuota
        UUID none = new UUID(0, 0);
        return recordRepository.fullTextSearch(q.strip(), all.isEmpty() ? List.of(none) : all, own.isEmpty() ?
                List.of(none) : own, actor.id());
    }

    // L'originale (records.service.ts) usa sempre `dto.ownerId ?? actor.id` a prescindere dallo
    // scope: un attore con permesso WRITE solo scope OWN poteva comunque intestare un record
    // (in create) o riassegnarlo (in update) a un ownerId arbitrario passato nel body, scavalcando
    // il senso stesso dello scope OWN. Qui chiudiamo deliberatamente questo gap: sotto scope OWN
    // l'ownerId è sempre forzato all'attore stesso, qualunque cosa il client mandi. Per scope
    // ALL/TEAM il comportamento resta quello originale (un admin/manager può assegnare/riassegnare
    // la proprietà di un record ad altri, es. assegnare un lead a un agente specifico).
    // rende effettivo FieldDef.isUnique (prima era un flag solo dichiarativo): nessun altro
    // record non cancellato dello stesso tipo puo' avere lo stesso valore. Confronto testuale
    // via data->>key (vedi RecordQueryService.hasDuplicateValue); i null/vuoti non contano.
    private void assertUniqueConstraints(ObjectType obj, Map<String, Object> data, UUID excludeId) {
        for (FieldDef f : obj.getFields()) {
            if (!f.isUnique()) {
                continue;
            }
            Object value = data.get(f.getKey());
            if (value == null || (value instanceof String s && s.isBlank())) {
                continue;
            }
            if (recordQueryService.hasDuplicateValue(obj.getId(), f.getKey(), String.valueOf(value), excludeId)) {
                throw new RecordValidationException(f.getLabel() + ": valore già esistente");
            }
        }
    }

    private UUID resolveOwnerId(Actor actor, PermScope scope, UUID requestedOwnerId, UUID currentOwnerId) {
        if (scope == PermScope.OWN) {
            // una API key non è una persona: quello che crea nasce senza proprietario, come con scope ALL, ma con OWN
            // non può intestarlo a nessuno
            return actor.type() == ActorType.USER ? actor.id() : currentOwnerId;
        }
        if (requestedOwnerId != null) {
            return requestedOwnerId;
        }
        if (currentOwnerId != null) {
            return currentOwnerId;
        }
        return actor.type() == ActorType.USER ? actor.id() : null;
    }

    // Enforcement record-level dello scope OWN in scrittura, con il messaggio dell'operazione
    private void assertOwnership(PermScope scope, Actor actor, Record rec, String message) {
        if (!RecordAccessService.inScope(actor, scope, rec)) {
            throw new RbacDeniedException(message);
        }
    }

    // i campi di sola lettura li scrive solo il CRM. Un valore mandato da fuori si ignora, senza errore: le schede rimandano
    // il record intero, compresi i campi che mostrano soltanto. Resta scrivibile solo un campo obbligatorio ancora vuoto:
    // senza un primo valore il record non si potrebbe nemmeno salvare
    private static void keepReadonly(ObjectType obj, Map<String, Object> incoming, Map<String, Object> current,
                                     Set<String> writable) {
        for (FieldDef f : obj.getFields()) {
            Object now = current.get(f.getKey());
            if (!f.isReadonly() || writable.contains(f.getKey()) || (now == null && f.isRequired())) continue;
            if (now != null) incoming.put(f.getKey(), now);
            else incoming.remove(f.getKey());
        }
    }

    // "status" nel body è la scorciatoia per il campo di stato del tipo: passa da data, quindi dalle opzioni ammesse e dalla
    // sola lettura. Prima finiva nella colonna così com'era, anche con un valore che il tipo non prevede
    private static void applyStatus(ObjectType obj, String requested, String current, Map<String, Object> data) {
        if (requested == null) return;
        RecordStatus.field(obj.getFields()).ifPresent(f -> {
            boolean known = f.getOptions() == null || f.getOptions().isEmpty()
                    || f.getOptions().stream().anyMatch(o -> requested.equals(String.valueOf(o.get("value"))));
            // rimandare indietro lo stato che il record ha già non è un errore, anche se il tipo non lo prevede più
            if (known || !requested.equals(current)) data.put(f.getKey(), requested);
        });
    }

    private ObjectType objectOrThrow(String key) {
        return objectTypeRepository.findByKey(key)
                .orElseThrow(() -> new NotFoundException("Object type '" + key + "' non trovato"));
    }

    // un collegamento aggiunto deve puntare a un record che esiste, del tipo dichiarato nel campo e leggibile da chi
    // scrive: il dettaglio mostra il record collegato, quindi bastava scrivere un id per leggerlo. Un solo messaggio per
    // tutti i casi, altrimenti si potrebbe chiedere quali id esistono. Quelli che c'erano già non si ricontrollano: chi
    // non vede l'azienda deve comunque poter correggere il telefono del contatto
    private void assertRelations(Actor actor, ObjectType obj, Map<String, Object> data, Map<String, Object> before) {
        Predicate<Record> readable = recordAccess.readable(actor);
        for (FieldDef f : obj.getFields()) {
            if (f.getType() != FieldType.RELATION) continue;
            List<UUID> known = extractIds(before.get(f.getKey()));
            for (UUID targetId : extractIds(data.get(f.getKey()))) {
                if (known.contains(targetId)) continue;
                recordRepository.findByIdAndIsDeletedFalse(targetId)
                        .filter(target -> RelationsService.acceptsTarget(f, target))
                        .filter(readable)
                        .orElseThrow(() -> new RecordValidationException(f.getLabel() + ": record collegato non trovato"));
            }
        }
    }

    private void syncRelationLinks(ObjectType obj, Record record, Map<String, Object> data) {
        for (FieldDef f : obj.getFields()) {
            if (f.getType() != FieldType.RELATION) continue;

            String relationKey = obj.getKey() + "." + f.getKey();
            List<UUID> targets = extractIds(data.get(f.getKey()));

            List<RecordLink> existing = recordLinkRepository.findBySource_Id(record.getId()).
                    stream()
                    .filter(l -> relationKey.equals(l.getRelationKey()))
                    .toList();

            existing.stream()
                    .filter(l -> !targets.contains(l.getTarget().getId()))
                    .forEach(recordLinkRepository::delete);

            for (UUID targetId : targets) {
                if (recordLinkRepository
                        .findBySource_IdAndTarget_IdAndRelationKey(record.getId(), targetId, relationKey).isPresent()) {
                    continue;
                }

                // target inesistente o cestinato
                recordRepository.findByIdAndIsDeletedFalse(targetId).ifPresent(target -> {
                    RecordLink link = new RecordLink();
                    link.setSource(record);
                    link.setTarget(target);
                    link.setRelationKey(relationKey);
                    recordLinkRepository.save(link);
                });
            }

        }
    }


    @SuppressWarnings("unchecked")
    private List<UUID> extractIds(Object value) {
        if (value == null) return List.of();

        List<Object> raw = value instanceof List<?> list ? (List<Object>) list : List.of(value);
        return raw.stream()
                .map(String::valueOf)
                .filter(s -> !s.isBlank())
                .map(s -> {
                    try {
                        return UUID.fromString(s);
                    } catch (IllegalArgumentException e) {
                        return null; // valore non UUID in data
                    }
                })
                .filter(Objects::nonNull)
                .toList();
    }

}
