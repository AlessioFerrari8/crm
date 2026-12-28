package app.crm.controllers;

import app.crm.dtos.CreateSavedViewDto;
import app.crm.dtos.SavedViewResponse;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.services.SavedViewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// Viste salvate della record-list. Risorsa personale (scoped su ownerId nel service), quindi
// niente @RequirePerm - stesso trattamento di NotificationController.
@RestController
@RequestMapping("/api/views")
@RequiredArgsConstructor
public class ViewsController {

    private final SavedViewService savedViewService;

    @GetMapping
    public ResponseEntity<List<SavedViewResponse>> list(@CurrentActor Actor actor, @RequestParam String objectKey) {
        return ResponseEntity.ok(savedViewService.list(actor, objectKey));
    }

    @PostMapping
    public ResponseEntity<SavedViewResponse> create(@CurrentActor Actor actor, @Valid @RequestBody CreateSavedViewDto dto) {
        return ResponseEntity.ok(savedViewService.create(actor, dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> remove(@CurrentActor Actor actor, @PathVariable UUID id) {
        savedViewService.remove(actor, id);
        return ResponseEntity.noContent().build();
    }
}
