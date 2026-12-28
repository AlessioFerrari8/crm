package app.crm.services;

import app.crm.dtos.CreateSavedViewDto;
import app.crm.dtos.SavedViewResponse;
import app.crm.entities.ObjectType;
import app.crm.entities.SavedView;
import app.crm.exceptions.NotFoundException;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.SavedViewRepository;
import app.crm.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Viste salvate personali: ogni operazione è scoped su ownerId = attore (stesso pattern
// personale di NotificationService: nessuna @RequirePerm, l'isolamento sta nelle query).
@Service
@RequiredArgsConstructor
public class SavedViewService {

    private final SavedViewRepository savedViewRepository;
    private final ObjectTypeRepository objectTypeRepository;
    private final RecordFilterCompiler filterCompiler;

    @Transactional(readOnly = true)
    public List<SavedViewResponse> list(Actor actor, String objectKey) {
        ObjectType type = objectTypeRepository.findByKey(objectKey).orElse(null);
        return savedViewRepository.findByOwnerIdAndObjectKeyOrderByCreatedAtAsc(actor.id(), objectKey).stream()
                .map(view -> response(view, type)).toList();
    }

    // un filtro su un campo eliminato è un errore: una vista salvata prima che il campo sparisse deve però continuare ad
    // aprirsi, senza quella condizione e dicendo quale manca
    private SavedViewResponse response(SavedView view, ObjectType type) {
        Set<String> removed = new LinkedHashSet<>();
        Map<String, Object> config = new LinkedHashMap<>(view.getConfig());
        if (type != null && config.get("filter") instanceof Map<?, ?> filter) {
            config.put("filter", withKnownFields(filter, type, removed));
        }
        return SavedViewResponse.of(view, config, List.copyOf(removed));
    }

    private Map<?, ?> withKnownFields(Map<?, ?> group, ObjectType type, Set<String> removed) {
        if (!(group.get("conditions") instanceof List<?> conditions)) return group;
        List<Object> known = new ArrayList<>();
        for (Object condition : conditions) {
            if (!(condition instanceof Map<?, ?> map)) continue;
            String field = String.valueOf(map.get("field"));
            if (RecordFilterCompiler.isGroup(map)) known.add(withKnownFields(map, type, removed));
            else if (filterCompiler.knows(type, field)) known.add(map);
            else removed.add(field);
        }
        Map<Object, Object> kept = new LinkedHashMap<>(group);
        kept.put("conditions", known);
        return kept;
    }

    @Transactional
    public SavedViewResponse create(Actor actor, CreateSavedViewDto dto) {
        SavedView view = new SavedView();
        view.setObjectKey(dto.getObjectKey());
        view.setName(dto.getName());
        view.setOwnerId(actor.id());
        view.setConfig(dto.getConfig());
        return response(savedViewRepository.saveAndFlush(view), objectTypeRepository.findByKey(dto.getObjectKey()).orElse(null));
    }

    public void remove(Actor actor, UUID id) {
        // findByIdAndOwnerId: una vista altrui risulta semplicemente inesistente (404, non 403 -
        // non riveliamo che l'id esiste)
        SavedView view = savedViewRepository.findByIdAndOwnerId(id, actor.id())
                .orElseThrow(() -> new NotFoundException("Vista non trovata"));
        savedViewRepository.delete(view);
    }
}
