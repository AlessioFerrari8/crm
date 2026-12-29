package app.crm.controllers;

import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.timeline.RelatedPanel;
import app.crm.timeline.RelatedService;
import app.crm.timeline.SummaryService;
import app.crm.timeline.TimelinePage;
import app.crm.timeline.TimelineService;
import app.crm.timeline.TimelineSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// i permessi dipendono dal record: li controllano i service
@RestController
@RequestMapping("/api/records/{id}")
@RequiredArgsConstructor
public class TimelineController {

    private final TimelineService timelineService;
    private final SummaryService summaryService;
    private final RelatedService relatedService;

    @GetMapping("/timeline")
    public TimelinePage timeline(@CurrentActor Actor actor, @PathVariable UUID id, @RequestParam(required = false) String cursor,
                                 @RequestParam(defaultValue = "30") int limit, @RequestParam(required = false) List<String> kinds,
                                 @RequestParam(defaultValue = "true") boolean related) {
        return timelineService.page(actor, id, cursor, limit, kinds, related);
    }

    @GetMapping("/summary")
    public TimelineSummary summary(@CurrentActor Actor actor, @PathVariable UUID id) {
        return summaryService.summary(actor, id);
    }

    @GetMapping("/related")
    public List<RelatedPanel> related(@CurrentActor Actor actor, @PathVariable UUID id) {
        return relatedService.panels(actor, id);
    }
}
