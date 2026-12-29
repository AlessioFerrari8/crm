package app.crm.services;

import app.crm.entities.FileObject;
import app.crm.entities.Workspace;
import app.crm.exceptions.BadRequestException;
import app.crm.exceptions.NotFoundException;
import app.crm.repositories.FileObjectRepository;
import app.crm.repositories.WorkspaceRepository;
import app.crm.security.Actor;
import app.crm.timeline.ActivityAccessService;
import app.crm.timeline.ActivityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

// I permessi sui file, per le richieste di chi ha un Actor: un allegato si legge e si aggiunge con i permessi del suo
// record o della sua attività. FileStorageService resta senza controlli perché lo usano anche i percorsi interni (mail, PDF, purge)
@Service
@RequiredArgsConstructor
public class FileAccessService {

    private final FileStorageService fileStorageService;
    private final FileObjectRepository fileObjectRepository;
    private final RecordAccessService recordAccess;
    private final ActivityAccessService activityAccess;
    private final ActivityRepository activities;
    private final RoleGuard roleGuard;
    private final WorkspaceRepository workspaceRepository;

    public FileObject upload(Actor actor, MultipartFile file, UUID recordId, boolean customerVisible) {
        if (recordId != null) {
            recordAccess.assertWritable(actor, recordId);
        }
        return fileStorageService.store(file, actor.id(), recordId, customerVisible);
    }

    @Transactional
    public FileObject uploadToActivity(Actor actor, MultipartFile file, UUID activityId) {
        activityAccess.assertEditable(actor, activityId);
        FileObject stored = fileStorageService.store(file, actor.id(), null);
        stored.setActivityId(activityId);
        return fileObjectRepository.save(stored);
    }

    // condividere un allegato con il cliente (o ritirarlo) è una modifica del record
    @Transactional
    public FileObject setCustomerVisible(Actor actor, UUID fileId, boolean customerVisible) {
        FileObject file = get(actor, fileId);
        if (file.getRecordId() == null) {
            throw new BadRequestException("Il file non è allegato a un record");
        }
        recordAccess.assertWritable(actor, file.getRecordId());
        file.setCustomerVisible(customerVisible);
        return fileObjectRepository.save(file);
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
        } else if (file.getActivityId() != null) {
            activities.findById(file.getActivityId()).filter(a -> activityAccess.canRead(actor, a))
                    .orElseThrow(() -> new NotFoundException("File non trovato"));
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
