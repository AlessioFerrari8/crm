package app.crm.timeline;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// recordIds: i record di cui parla, il principale per primo
public record NewActivity(String kind, String direction, String channel, String subject, String bodyText, String bodyHtml,
                          Instant occurredAt, Integer durationMin, String outcome, String status, String source,
                          UUID authorId, String authorName, UUID eventId, List<UUID> recordIds) {
}
