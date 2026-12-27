package app.crm.controllers;

import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.services.AnalyticsService;
import app.crm.services.today.TodayService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Niente @RequirePerm: ogni serie applica il permesso del tipo che conta
@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final TodayService todayService;

    @GetMapping("/{metric}")
    public ResponseEntity<List<?>> metric(@CurrentActor Actor actor, @PathVariable String metric) {
        List<?> result = switch (metric) {
            case "revenue" -> analyticsService.revenue(actor, todayService.now());
            case "pipeline" -> analyticsService.pipeline(actor);
            case "activity" -> analyticsService.activity(actor, todayService.now());
            default -> List.of();
        };
        return ResponseEntity.ok(result);
    }
}
