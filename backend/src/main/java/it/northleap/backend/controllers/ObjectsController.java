package it.northleap.backend.controllers;

import it.northleap.backend.dtos.CreateObjectTypeDto;
import it.northleap.backend.dtos.FieldDefDto;
import it.northleap.backend.dtos.ObjectTypeView;
import it.northleap.backend.dtos.UpdateObjectTypeDto;
import it.northleap.backend.security.PermAction;
import it.northleap.backend.security.RequirePerm;
import it.northleap.backend.services.ObjectTypeViews;
import it.northleap.backend.services.ObjectsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Porting di objects.controller.ts. Stessa scelta (quirk) dell'originale: la gestione di
// ObjectType/FieldDef è gated dalla risorsa RBAC "page", non da una risorsa dedicata.
@RestController
@RequestMapping("/api/objects")
@RequiredArgsConstructor
public class ObjectsController {

    private final ObjectsService objectsService;
    private final ObjectTypeViews views;

    @GetMapping
    @RequirePerm(resource = "page", action = PermAction.READ)
    public ResponseEntity<List<ObjectTypeView>> list() {
        return ResponseEntity.ok(views.of(objectsService.list()));
    }

    @GetMapping("/{key}")
    @RequirePerm(resource = "page", action = PermAction.READ)
    public ResponseEntity<ObjectTypeView> get(@PathVariable String key) {
        return ResponseEntity.ok(views.of(objectsService.get(key)));
    }

    @PostMapping
    @RequirePerm(resource = "page", action = PermAction.WRITE)
    public ResponseEntity<ObjectTypeView> create(@Valid @RequestBody CreateObjectTypeDto dto) {
        return ResponseEntity.ok(views.of(objectsService.create(dto)));
    }

    @PatchMapping("/{key}")
    @RequirePerm(resource = "page", action = PermAction.WRITE)
    public ResponseEntity<ObjectTypeView> update(@PathVariable String key, @RequestBody UpdateObjectTypeDto dto) {
        return ResponseEntity.ok(views.of(objectsService.update(key, dto)));
    }

    @DeleteMapping("/{key}")
    @RequirePerm(resource = "page", action = PermAction.WRITE)
    public ResponseEntity<Void> remove(@PathVariable String key) {
        objectsService.remove(key);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{key}/fields")
    @RequirePerm(resource = "page", action = PermAction.WRITE)
    public ResponseEntity<ObjectTypeView> addField(@PathVariable String key, @Valid @RequestBody FieldDefDto dto) {
        return ResponseEntity.ok(views.of(objectsService.addField(key, dto)));
    }

    @PatchMapping("/{key}/fields/{fieldKey}")
    @RequirePerm(resource = "page", action = PermAction.WRITE)
    public ResponseEntity<ObjectTypeView> updateField(
            @PathVariable String key,
            @PathVariable String fieldKey,
            @RequestBody FieldDefDto dto
    ) {
        return ResponseEntity.ok(views.of(objectsService.updateField(key, fieldKey, dto)));
    }

    @DeleteMapping("/{key}/fields/{fieldKey}")
    @RequirePerm(resource = "page", action = PermAction.WRITE)
    public ResponseEntity<ObjectTypeView> removeField(@PathVariable String key, @PathVariable String fieldKey) {
        return ResponseEntity.ok(views.of(objectsService.removeField(key, fieldKey)));
    }
}
