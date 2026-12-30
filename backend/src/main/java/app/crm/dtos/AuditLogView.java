package app.crm.dtos;

import app.crm.entities.AuditLog;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// una riga del registro come la legge un amministratore: quella salvata, con il diff che le passa AuditQueryService
public record AuditLogView(UUID id, UUID actorId, String actorType, String action, String resource, String resourceId,
                           Map<String, Object> diff, String ip, Instant createdAt) {

    public static AuditLogView from(AuditLog l, Map<String, Object> diff) {
        return new AuditLogView(l.getId(), l.getActorId(), l.getActorType(), l.getAction(), l.getResource(), l.getResourceId(),
                diff, l.getIp(), l.getCreatedAt());
    }
}
