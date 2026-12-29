package app.crm.controllers;

import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.timeline.ActivityDto;
import app.crm.timeline.ActivityService;
import app.crm.timeline.ActivityView;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// i permessi dipendono dai record collegati: li controlla ActivityService
@RestController
@RequestMapping("/api/activities")
@RequiredArgsConstructor
public class ActivityController {

    private final ActivityService activityService;

    @GetMapping("/{id}")
    public ActivityView one(@CurrentActor Actor actor, @PathVariable UUID id) {
        return activityService.view(actor, id);
    }

    @PostMapping
    public ActivityView create(@CurrentActor Actor actor, @RequestBody ActivityDto dto, HttpServletRequest request) {
        return activityService.create(actor, dto, request.getRemoteAddr());
    }

    @PatchMapping("/{id}")
    public ActivityView update(@CurrentActor Actor actor, @PathVariable UUID id, @RequestBody ActivityDto dto) {
        return activityService.update(actor, id, dto);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@CurrentActor Actor actor, @PathVariable UUID id) {
        activityService.delete(actor, id);
    }
}
