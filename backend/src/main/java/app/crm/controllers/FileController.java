package app.crm.controllers;

import app.crm.dtos.UpdateFileDto;
import app.crm.entities.FileObject;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.services.FileAccessService;
import app.crm.services.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import jakarta.validation.Valid;

// Porting di FilesController (files.module.ts). Niente @RequirePerm: la risorsa è il tipo del record a cui il file è
// allegato, quindi i permessi li controlla FileAccessService (l'originale chiedeva solo di essere autenticati)
@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileAccessService fileAccessService;
    private final FileStorageService fileStorageService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileObject> upload(
            @CurrentActor Actor actor,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "recordId", required = false) UUID recordId,
            @RequestParam(value = "activityId", required = false) UUID activityId,
            @RequestParam(value = "customerVisible", defaultValue = "false") boolean customerVisible
    ) {
        if (activityId != null) return ResponseEntity.ok(fileAccessService.uploadToActivity(actor, file, activityId));
        return ResponseEntity.ok(fileAccessService.upload(actor, file, recordId, customerVisible));
    }

    // condivide l'allegato nel portale clienti, o lo ritira
    @PatchMapping("/{id}")
    public ResponseEntity<FileObject> update(@CurrentActor Actor actor, @PathVariable UUID id, @Valid @RequestBody UpdateFileDto dto) {
        return ResponseEntity.ok(fileAccessService.setCustomerVisible(actor, id, dto.customerVisible()));
    }

    // allegati di un record (per la sezione "Allegati" del dettaglio record)
    @GetMapping
    public ResponseEntity<java.util.List<FileObject>> listByRecord(@CurrentActor Actor actor, @RequestParam("recordId") UUID recordId) {
        return ResponseEntity.ok(fileAccessService.listByRecord(actor, recordId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Resource> download(@CurrentActor Actor actor, @PathVariable UUID id) {
        FileObject file = fileAccessService.get(actor, id);
        Resource resource = new FileSystemResource(fileStorageService.resolveOnDisk(file));

        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.getFilename(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(safeMediaType(file.getMime()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(resource);
    }

    // il mime è salvato dal client all'upload: un valore malformato farebbe lanciare
    // MediaType.parseMediaType (InvalidMediaTypeException) → 500 sul download. Si ricade su
    // application/octet-stream, che con Content-Disposition: attachment forza comunque il download.
    private MediaType safeMediaType(String mime) {
        if (mime == null || mime.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(mime);
        } catch (org.springframework.http.InvalidMediaTypeException e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
