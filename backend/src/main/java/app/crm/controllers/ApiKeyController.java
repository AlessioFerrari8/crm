package app.crm.controllers;

import app.crm.dtos.ApiKeyCreatedResponse;
import app.crm.dtos.ApiKeySummary;
import app.crm.dtos.CreateApiKeyDto;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.security.PermAction;
import app.crm.security.RequirePerm;
import app.crm.services.ApiKeyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// Porting di ApiKeysController (api-keys.module.ts).
@RestController
@RequestMapping("/api/api-keys")
@RequiredArgsConstructor
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    @GetMapping
    @RequirePerm(resource = "apikey", action = PermAction.READ)
    public ResponseEntity<List<ApiKeySummary>> list() {
        return ResponseEntity.ok(apiKeyService.list());
    }

    @PostMapping
    @RequirePerm(resource = "apikey", action = PermAction.WRITE)
    public ResponseEntity<ApiKeyCreatedResponse> create(@CurrentActor Actor actor, @Valid @RequestBody CreateApiKeyDto dto) {
        return ResponseEntity.ok(apiKeyService.create(actor, dto));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(resource = "apikey", action = PermAction.WRITE)
    public ResponseEntity<Void> revoke(@CurrentActor Actor actor, @PathVariable UUID id) {
        apiKeyService.revoke(actor, id);
        return ResponseEntity.noContent().build();
    }
}
