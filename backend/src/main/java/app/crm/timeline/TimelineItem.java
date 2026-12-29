package app.crm.timeline;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Una voce della cronologia. origin è il record collegato da cui arriva, null se è del record aperto. data porta quello che
// vale per un tipo solo
public record TimelineItem(UUID id, String kind, Instant at, String direction, String channel, String title, String text,
                           String author, String outcome, Integer durationMin, String status, Origin origin,
                           List<TimelineFile> files, Map<String, Object> data) {

    public record Origin(UUID id, String objectKey, String title) {
    }

    // lo stesso ordine di Postgres: UUID.compareTo confronta con il segno, il database no
    static final Comparator<TimelineItem> NEWEST_FIRST = Comparator.comparing(TimelineItem::at)
            .thenComparing(item -> item.id().toString()).reversed();
}
