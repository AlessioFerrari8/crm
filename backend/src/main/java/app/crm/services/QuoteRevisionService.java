package app.crm.services;

import app.crm.entities.Record;
import app.crm.exceptions.NotFoundException;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class QuoteRevisionService {

    private final RecordRepository recordRepository;
    private final RecordAccessService recordAccess;
    private final RecordWriter recordWriter;
    private final DocumentLineService documentLineService;

    // la revisione è una bozza da modificare e mandare di nuovo: del padre porta il contenuto e le righe, non il link,
    // le date e la risposta del cliente. Il padre resta leggibile, ma superato
    @Transactional
    public Record revise(Actor actor, UUID quoteId) {
        Record parent = recordRepository.findByIdAndIsDeletedFalse(quoteId)
                .filter(r -> "quote".equals(r.getObjectType().getKey()))
                .orElseThrow(() -> new NotFoundException("Preventivo non trovato"));
        recordAccess.assertWritable(actor, quoteId);
        recordWriter.lock(List.of(parent));

        // un preventivo appena creato e mai compilato ha data null
        Map<String, Object> parentData = parent.getData() != null ? parent.getData() : Map.of();
        Map<String, Object> data = new LinkedHashMap<>(parentData);
        data.keySet().removeIf(QuoteAcceptService::belongsToAcceptance);
        data.put("status", "draft");
        data.put("previousVersion", parent.getId().toString());

        // il suffisso è progressivo per padre, non globale. Il "+2" non è un errore: la prima revisione di 2025-13 si
        // chiama 2025-13_2, il padre è implicitamente la 1. Senza numero sul padre, la revisione ne prende uno nuovo
        String parentNumber = Objects.toString(parentData.get("number"), "");
        if (!parentNumber.isBlank()) {
            long existing = recordRepository.countRevisionsOf(parent.getObjectType().getId(), parentNumber + "_");
            data.put("number", parentNumber + "_" + (existing + 2));
        }

        // SYSTEM: da fuori i campi di sola lettura si scartano, e una revisione senza righe perderebbe i totali
        Record revision = recordWriter.create(actor, parent.getObjectType(), data,
                new WriteOptions(null, null, parent.getOwnerId(), null, WriteOrigin.SYSTEM, true));
        documentLineService.copyLines(actor, parent.getId(), revision.getId());

        // il link già mandato non deve più accettare
        recordWriter.update(actor, parent, Collections.singletonMap("acceptToken", null),
                new WriteOptions(null, DocumentLockGuard.SUPERSEDED, null, null, WriteOrigin.SYSTEM, true));
        return revision;
    }
}
