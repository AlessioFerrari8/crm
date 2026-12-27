package app.crm.services;

import app.crm.dtos.DuplicateCandidateDto;
import app.crm.entities.ObjectType;
import app.crm.entities.PermScope;
import app.crm.exceptions.BadRequestException;
import app.crm.exceptions.NotFoundException;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.PermAction;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class DuplicateFinderService {

    // la soglia più bassa che offre l'interfaccia. A zero ogni coppia di record è un "duplicato"
    private static final double MIN_THRESHOLD = 0.3;

    private final RecordRepository recordRepository;
    private final ObjectTypeRepository objectTypeRepository;
    private final RecordAccessService recordAccess;

    public List<DuplicateCandidateDto> find(Actor actor, String objectKey, double threshold) {
        PermScope scope = recordAccess.authorize(actor, objectKey, PermAction.READ);
        ObjectType type = objectTypeRepository.findByKey(objectKey)
                .orElseThrow(() -> new NotFoundException("Object type not found"));

        // i titoli servono per la UI di confronto affiancato: una seconda lettura
        // in blocco invece di N query dentro il ciclo
        List<RecordRepository.DuplicatePair> pairs;
        try {
            pairs = recordRepository.findDuplicates(type.getId(), Math.max(MIN_THRESHOLD, threshold),
                    RecordAccessService.ownerFilter(actor, scope));
        } catch (QueryTimeoutException e) {
            throw new BadRequestException("Ci sono troppi record da confrontare: prova con una somiglianza più alta");
        }
        var ids = pairs.stream()
                .flatMap(p -> Stream.of(p.getLeftId(), p.getRightId())).distinct().toList();
        Map<UUID, String> titles = new HashMap<>();
        recordRepository.findAllById(ids)
                .forEach(r -> titles.put(r.getId(), r.getTitle() != null ? r.getTitle() : ""));

        return pairs.stream()
                .map(p -> new DuplicateCandidateDto(
                        p.getLeftId(), titles.get(p.getLeftId()),
                        p.getRightId(), titles.get(p.getRightId()),
                        p.getScore()))
                .toList();

    }
}
