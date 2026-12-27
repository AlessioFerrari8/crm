package it.northleap.backend.services;

import it.northleap.backend.dtos.UpsertRecordDto;
import it.northleap.backend.entities.Record;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class QuoteRevisionService {

    private final RecordRepository recordRepository;
    private final RecordAccessService recordAccess;
    private final RecordsService recordsService;
    private final DocumentLineService documentLineService;

    // la revisione è una bozza da modificare e mandare di nuovo: del padre porta il contenuto e le righe, non il link,
    // le date e la risposta del cliente. Il padre resta leggibile, ma superato
    @Transactional
    public Record revise(Actor actor, UUID quoteId) {
        Record parent = recordRepository.findByIdAndIsDeletedFalse(quoteId)
                .filter(r -> "quote".equals(r.getObjectType().getKey()))
                .orElseThrow(() -> new NotFoundException("Preventivo non trovato"));
        recordAccess.assertWritable(actor, quoteId);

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

        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setOwnerId(actor.id());
        dto.setData(data);
        // create scarta i campi di sola lettura: una revisione senza righe perderebbe i totali
        Record revision = recordsService.createInternal(actor, "quote", dto, null);
        documentLineService.copyLines(parent.getId(), revision.getId());

        RecordStatus.write(parent, DocumentLockGuard.SUPERSEDED);
        // il link già mandato non deve più accettare: write ha appena messo in data una mappa nuova
        parent.getData().remove("acceptToken");
        recordRepository.save(parent);
        return revision;
    }
}
