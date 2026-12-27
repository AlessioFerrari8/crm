package app.crm.dtos;

import app.crm.entities.SavedView;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// removedFields: i campi nominati dal filtro che il tipo non ha più. In config quelle condizioni non ci sono già più
public record SavedViewResponse(UUID id, String objectKey, String name, UUID ownerId, Map<String, Object> config,
                                Instant createdAt, List<String> removedFields) {

    public static SavedViewResponse of(SavedView view, Map<String, Object> config, List<String> removedFields) {
        return new SavedViewResponse(view.getId(), view.getObjectKey(), view.getName(), view.getOwnerId(), config,
                view.getCreatedAt(), removedFields);
    }
}
