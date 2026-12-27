package app.crm.controllers;

import app.crm.dtos.CreateRoleDto;
import app.crm.dtos.RoleResponse;
import app.crm.dtos.SetPermissionsDto;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.security.PermAction;
import app.crm.security.RequirePerm;
import app.crm.services.RolesService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// Ruoli e permessi gestiti sotto la risorsa RBAC "user" (chi gestisce gli utenti gestisce anche
// ruoli/permessi), stessa scelta del riferimento (rbac.module.ts).
@RestController
@RequestMapping("/api/roles")
@RequiredArgsConstructor
public class RolesController {

    private final RolesService rolesService;

    @GetMapping
    @RequirePerm(resource = "user", action = PermAction.READ)
    public ResponseEntity<List<RoleResponse>> list() {
        return ResponseEntity.ok(rolesService.list());
    }

    @PostMapping
    @RequirePerm(resource = "user", action = PermAction.WRITE)
    public ResponseEntity<RoleResponse> create(@CurrentActor Actor actor, @Valid @RequestBody CreateRoleDto dto) {
        return ResponseEntity.ok(rolesService.create(actor, dto));
    }

    @PutMapping("/{id}/permissions")
    @RequirePerm(resource = "user", action = PermAction.WRITE)
    public ResponseEntity<RoleResponse> setPermissions(
            @CurrentActor Actor actor,
            @PathVariable UUID id,
            @Valid @RequestBody SetPermissionsDto dto
    ) {
        return ResponseEntity.ok(rolesService.setPermissions(actor, id, dto));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(resource = "user", action = PermAction.WRITE)
    public ResponseEntity<Void> remove(@CurrentActor Actor actor, @PathVariable UUID id) {
        rolesService.remove(actor, id);
        return ResponseEntity.noContent().build();
    }
}
