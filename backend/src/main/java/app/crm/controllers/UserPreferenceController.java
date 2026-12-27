package app.crm.controllers;

import app.crm.dtos.UserPreferenceDto;
import app.crm.entities.UserPreference;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.services.UserPreferenceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me/preferences")
@RequiredArgsConstructor
public class UserPreferenceController {
    private final UserPreferenceService userPreferenceService;

    @GetMapping
    public ResponseEntity<UserPreference> get(@CurrentActor Actor actor) {
        return ResponseEntity.ok(userPreferenceService.get(actor));
    }

    @PutMapping
    public ResponseEntity<UserPreference> save(@CurrentActor Actor actor, @Valid @RequestBody UserPreferenceDto dto) {
        return ResponseEntity.ok(userPreferenceService.save(actor, dto));
    }
}
