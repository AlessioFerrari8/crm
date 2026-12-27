package app.crm.controllers;


import app.crm.dtos.DocumentLineDto;
import app.crm.dtos.DocumentLineResponse;
import app.crm.entities.DocumentLine;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.services.DocumentLineService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/records/{documentId}/lines")
@RequiredArgsConstructor
public class DocumentLineController {

    private final DocumentLineService documentLineService;

    @GetMapping
    public ResponseEntity<List<DocumentLineResponse>> list(@CurrentActor Actor actor,
                                                           @PathVariable UUID documentId) {
        return ResponseEntity.ok(documentLineService.list(actor, documentId)
                .stream().map(DocumentLineResponse::of).toList());
    }

    @PutMapping
    public ResponseEntity<List<DocumentLineResponse>> replace(@CurrentActor Actor actor,
                                                              @PathVariable UUID documentId,
                                                              @Valid @RequestBody List<DocumentLineDto> lines) {
        return ResponseEntity.ok(documentLineService.replaceAll(actor, documentId, lines)
                .stream().map(DocumentLineResponse::of).toList());
    }



}
