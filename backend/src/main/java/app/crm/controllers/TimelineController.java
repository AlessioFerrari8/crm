package app.crm.controllers;

import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.timeline.TimelinePage;
import app.crm.timeline.TimelineService;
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

    @GetMapping("/timeline")
    public TimelinePage timeline(@CurrentActor Actor actor, @PathVariable UUID id, @RequestParam(required = false) String cursor,
                                 @RequestParam(defaultValue = "30") int limit, @RequestParam(required = false) List<String> kinds,
                                 @RequestParam(defaultValue = "true") boolean related) {
        return timelineService.page(actor, id, cursor, limit, kinds, related);
    }
}
