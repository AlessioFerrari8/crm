package it.northleap.backend.services;

import it.northleap.backend.dtos.CreateLinkDto;
import it.northleap.backend.entities.FieldDef;
import it.northleap.backend.entities.FieldType;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.RecordLink;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.repositories.RecordLinkRepository;
import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

// Porting di RelationsService (relations.module.ts): CRUD sui RecordLink. RBAC dinamico come in
// RecordsService - la risorsa è l'objectType.key del record sorgente, non nota a tempo di
// annotazione, quindi niente @RequirePerm qui.
@Service
@RequiredArgsConstructor
public class RelationsService {

    private final RecordLinkRepository recordLinkRepository;
    private final RecordAccessService recordAccess;

    // stesso filtro di RecordsService.findOne: i collegamenti verso record cestinati non si
    // mostrano, ma restano a DB per il ripristino (vedi RecordLinkRepository). La risposta porta il record
    // collegato per intero, quindi restano fuori anche quelli che chi chiede non potrebbe aprire
    @Transactional(readOnly = true)
    public List<RecordLink> list(Actor actor, UUID recordId) {
        recordAccess.assertReadable(actor, recordId);
        Predicate<Record> readable = recordAccess.readable(actor);
        List<RecordLink> links = new ArrayList<>();
        recordLinkRepository.findBySource_IdAndTarget_IsDeletedFalse(recordId).stream()
                .filter(l -> readable.test(l.getTarget())).forEach(links::add);
        recordLinkRepository.findByTarget_IdAndSource_IsDeletedFalse(recordId).stream()
                .filter(l -> readable.test(l.getSource())).forEach(links::add);
        return links;
    }

    @Transactional
    public RecordLink create(Actor actor, UUID sourceId, CreateLinkDto dto) {
        Record source = recordAccess.assertWritable(actor, sourceId);
        // il target si carica (niente getReferenceById): il link viene serializzato così com'è nella risposta
        // HTTP, e un proxy Hibernate non inizializzato trapela la proprietà interna hibernateLazyInitializer
        // nel JSON quando Jackson lo attraversa - trovato in smoke test live, non un problema teorico.
        // Dev'essere leggibile: la risposta e il dettaglio lo mostrano, senza controllo collegare voleva dire leggere
        Record target = recordAccess.assertReadable(actor, dto.getTargetId());
        assertDeclaredTarget(source.getObjectType(), dto.getRelationKey(), target);

        RecordLink link = recordLinkRepository
                .findBySource_IdAndTarget_IdAndRelationKey(sourceId, dto.getTargetId(), dto.getRelationKey())
                .orElseGet(RecordLink::new);
        link.setSource(source);
        link.setTarget(target);
        link.setRelationKey(dto.getRelationKey());
        link.setData(dto.getData());
        recordLinkRepository.save(link);
        return link;
    }

    @Transactional
    public void remove(Actor actor, UUID linkId) {
        RecordLink link = recordLinkRepository.findById(linkId)
                .orElseThrow(() -> new NotFoundException("Link non trovato"));
        recordAccess.assertWritable(actor, link.getSource().getId());
        recordLinkRepository.delete(link);
    }

    // una chiave libera ("related") accetta qualunque tipo. "contact.company" è un campo dichiarato e deve puntare al
    // tipo che dichiara
    private void assertDeclaredTarget(ObjectType sourceType, String relationKey, Record target) {
        for (FieldDef f : sourceType.getFields()) {
            if (f.getType() == FieldType.RELATION && relationKey.equals(sourceType.getKey() + "." + f.getKey())
                    && !acceptsTarget(f, target)) {
                throw new BadRequestException(f.getLabel() + ": tipo di record non ammesso");
            }
        }
    }

    // config.targetObject del campo RELATION; se manca, il campo accetta tutto
    static boolean acceptsTarget(FieldDef relation, Record target) {
        Object expected = relation.getConfig() == null ? null : relation.getConfig().get("targetObject");
        return expected == null || expected.toString().isBlank() || expected.equals(target.getObjectType().getKey());
    }
}
