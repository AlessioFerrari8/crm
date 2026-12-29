package app.crm.timeline;

import java.util.List;

public record TimelinePage(List<TimelineItem> items, String nextCursor) {
}
