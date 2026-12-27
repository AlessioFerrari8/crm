package app.crm.services;

import app.crm.dtos.BulkAction;
import app.crm.dtos.BulkRecordsRequest;
import app.crm.dtos.BulkResult;
import app.crm.dtos.QueryRecordsDto;
import app.crm.dtos.RecordDetailResponse;
import app.crm.dtos.RecordQueryResponse;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.*;
import app.crm.entities.Record;
import app.crm.exceptions.NotFoundException;
import app.crm.exceptions.RbacDeniedException;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordLinkRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import app.crm.security.PermAction;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.List;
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

    private final ObjectTypeRepository objectTypeRepository;
    private final RecordRepository recordRepository;
    private final RecordLinkRepository recordLinkRepository;
    private final RecordQueryService recordQueryService;
    private final RbacService rbacService;
    private final RelationTitleService relationTitleService;
    private final RecordWriter recordWriter;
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
        return create(actor, key, dto, ip, originOf(actor));
    }

    // per chi non scrive dalle schermate né con una chiave API, e lo dichiara: posta in arrivo, calendario collegato, assistente.
    // I primi due possono valorizzare anche i campi di sola lettura, che servono proprio a mostrare quello che arriva da lì
    @Transactional
    public Record createInternal(Actor actor, String key, UpsertRecordDto dto, String ip, WriteOrigin origin) {
        return create(actor, key, dto, ip, origin);
    }

    private Record create(Actor actor, String key, UpsertRecordDto dto, String ip, WriteOrigin origin) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        return recordWriter.create(actor, objectOrThrow(key), dto.getData(), options(dto, scope, ip, origin));
    }

    @Transactional
    public Record update(Actor actor, String key, UUID id, UpsertRecordDto dto, String ip) {
        return update(actor, key, id, dto, ip, originOf(actor));
    }

    // vedi createInternal
    @Transactional
    public Record updateInternal(Actor actor, String key, UUID id, UpsertRecordDto dto, String ip, WriteOrigin origin) {
        return update(actor, key, id, dto, ip, origin);
    }

    private Record update(Actor actor, String key, UUID id, UpsertRecordDto dto, String ip, WriteOrigin origin) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        Record existing = existing(key, id);
        assertOwnership(scope, actor, existing, "Puoi modificare solo i tuoi record");
        return recordWriter.update(actor, existing, dto.getData(), options(dto, scope, ip, origin));
    }

    @Transactional
    public void remove(Actor actor, String key, UUID id, String ip) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        Record existing = existing(key, id);
        assertOwnership(scope, actor, existing, "Puoi eliminare solo i tuoi record");
        recordWriter.delete(actor, existing, WriteOptions.of(originOf(actor), ip));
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

        // un record rifiutato (una fattura trasmessa, un valore non valido) annulla tutta l'operazione: meglio di un "fatto"
        // parziale
        WriteOptions options = WriteOptions.of(originOf(actor), ip);
        if (req.getAction() == BulkAction.DELETE) {
            recordWriter.deleteAll(actor, records, options);
        } else {
            recordWriter.updateAll(actor, records, req.getSet() != null ? req.getSet() : Map.of(), options);
        }
        return new BulkResult(records.size(), skipped);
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

    // ripristino dal cestino: inverso del soft-delete di remove()
    @Transactional
    public Record restore(Actor actor, String key, UUID id, String ip) {
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        ObjectType obj = objectOrThrow(key);
        Record record = recordRepository.findById(id)
                .filter(Record::isDeleted)
                .filter(r -> r.getObjectType().getId().equals(obj.getId()))
                .orElseThrow(() -> new NotFoundException("Record non trovato nel cestino"));

        assertOwnership(scope, actor, record, "Puoi ripristinare solo i tuoi record");

        return recordWriter.restore(actor, record, WriteOptions.of(originOf(actor), ip));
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

    // sotto scope OWN il proprietario mandato nel body si ignora: chi vede solo i suoi record non può intestarne uno ad altri.
    // Con gli altri scope sì, è così che si assegna un lead a un agente
    private static WriteOptions options(UpsertRecordDto dto, PermScope scope, String ip, WriteOrigin origin) {
        return new WriteOptions(dto.getTitle(), dto.getStatus(), scope == PermScope.OWN ? null : dto.getOwnerId(), ip, origin,
                true);
    }

    private static WriteOrigin originOf(Actor actor) {
        return actor.type() == ActorType.APIKEY ? WriteOrigin.API : WriteOrigin.USER;
    }

    private Record existing(String key, UUID id) {
        UUID typeId = objectOrThrow(key).getId();
        return recordRepository.findByIdAndIsDeletedFalse(id)
                .filter(r -> r.getObjectType().getId().equals(typeId))
                .orElseThrow(() -> new NotFoundException("Record non trovato"));
    }

    // Enforcement record-level dello scope OWN in scrittura, con il messaggio dell'operazione
    private void assertOwnership(PermScope scope, Actor actor, Record rec, String message) {
        if (!RecordAccessService.inScope(actor, scope, rec)) {
            throw new RbacDeniedException(message);
        }
    }

    private ObjectType objectOrThrow(String key) {
        return objectTypeRepository.findByKey(key)
                .orElseThrow(() -> new NotFoundException("Object type '" + key + "' non trovato"));
    }
}
