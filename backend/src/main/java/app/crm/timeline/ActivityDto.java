package app.crm.timeline;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// Quello che si manda per creare un'attività o, con i soli campi da cambiare, per modificarla. In modifica un testo vuoto o
// una durata a zero cancellano il valore; recordIds, eventId e nextTask valgono solo alla creazione
public record ActivityDto(String kind, String direction, String channel, String subject, String body, Instant occurredAt,
                          Integer durationMin, String outcome, List<UUID> recordIds, UUID eventId, NextTask nextTask) {

    public record NextTask(String title, String dueDate) {
    }
}
