package app.crm.controllers;

import app.crm.security.CurrentActor;
import app.crm.security.Actor;
import app.crm.dtos.CreateObjectTypeDto;
import app.crm.dtos.FieldDefDto;
import app.crm.dtos.ObjectTypeView;
import app.crm.dtos.UpdateObjectTypeDto;
import app.crm.security.PermAction;
import app.crm.security.RequirePerm;
import app.crm.services.ObjectTypeViews;
import app.crm.services.ObjectsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Porting di objects.controller.ts. Stessa scelta (quirk) dell'originale: la gestione di
// ObjectType/FieldDef è gated dalla risorsa RBAC "page", non da una risorsa dedicata. Leggere invece serve a chiunque
// apra una scheda: che cosa può vedere lo decide ObjectsService.
@RestController
@RequestMapping("/api/objects")
@RequiredArgsConstructor
public class ObjectsController {

    private final ObjectsService objectsService;
    private final ObjectTypeViews views;

    @GetMapping
    public ResponseEntity<List<ObjectTypeView>> list(@CurrentActor Actor actor,
                                                     @RequestParam(defaultValue = "false") boolean all) {
        return ResponseEntity.ok(views.of(objectsService.list(actor, all)));
    }

    @GetMapping("/{key}")
    public ResponseEntity<ObjectTypeView> get(@CurrentActor Actor actor, @PathVariable String key) {
        return ResponseEntity.ok(views.of(objectsService.get(actor, key)));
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
