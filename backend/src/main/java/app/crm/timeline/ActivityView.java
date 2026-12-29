package app.crm.timeline;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// records: solo quelli che chi chiede può leggere. nextTaskId: l'attività da fare nata insieme, solo nella risposta alla creazione
public record ActivityView(UUID id, String kind, String direction, String channel, String subject, String body,
                           Instant occurredAt, Integer durationMin, String outcome, String status, String source,
                           UUID authorId, String author, UUID eventId, List<LinkedRecord> records, List<TimelineFile> files,
                           Instant createdAt, Instant updatedAt, boolean canEdit, UUID nextTaskId) {

    public record LinkedRecord(UUID id, String objectKey, String title, String role) {
    }
}
