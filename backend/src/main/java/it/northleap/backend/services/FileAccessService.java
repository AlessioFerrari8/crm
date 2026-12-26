package it.northleap.backend.services;

import it.northleap.backend.entities.FileObject;
import it.northleap.backend.entities.Workspace;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.repositories.WorkspaceRepository;
import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

// I permessi sui file, per le richieste di chi ha un Actor: un allegato si legge e si aggiunge con i permessi del suo
// record. FileStorageService resta senza controlli perché lo usano anche i percorsi interni (mail, PDF, purge)
@Service
@RequiredArgsConstructor
public class FileAccessService {

    private final FileStorageService fileStorageService;
    private final RecordAccessService recordAccess;
    private final RoleGuard roleGuard;
    private final WorkspaceRepository workspaceRepository;

    public FileObject upload(Actor actor, MultipartFile file, UUID recordId) {
        if (recordId != null) {
            recordAccess.assertWritable(actor, recordId);
        }
        return fileStorageService.store(file, actor.id(), recordId);
    }

    public List<FileObject> listByRecord(Actor actor, UUID recordId) {
        recordAccess.assertReadable(actor, recordId);
        return fileStorageService.listByRecord(recordId);
    }

    public FileObject get(Actor actor, UUID fileId) {
        FileObject file = fileStorageService.get(fileId);
        // il logo del workspace lo vede chiunque sia dentro, come nome e colore. Può essere anche un allegato: dalla UI
        // un file si carica solo così
        if (isWorkspaceLogo(fileId)) {
            return file;
        }
        if (file.getRecordId() != null) {
            recordAccess.assertReadable(actor, file.getRecordId());
        } else if (!actor.id().equals(file.getUploadedBy()) && !roleGuard.isAdmin(actor)) {
            // stesso 404 di un file inesistente
            throw new NotFoundException("File non trovato");
        }
        return file;
    }

    private boolean isWorkspaceLogo(UUID fileId) {
        return workspaceRepository.findTopByOrderByCreatedAtAsc()
                .map(Workspace::getLogoUrl)
                .filter(url -> url.endsWith("/api/files/" + fileId))
                .isPresent();
    }
}
