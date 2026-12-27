package it.northleap.backend.dtos;

import it.northleap.backend.entities.WebhookDirection;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// La risposta di create(): l'unico momento in cui il segreto si vede in chiaro. Nel database va cifrato, quindi non può
// essere l'entity
public record CreatedWebhook(UUID id, WebhookDirection direction, String name, String url, String secret,
                             List<String> events, boolean active, Instant createdAt) {
}
