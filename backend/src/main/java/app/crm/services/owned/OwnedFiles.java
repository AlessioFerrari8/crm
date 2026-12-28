package app.crm.services.owned;

import app.crm.entities.FileObject;
import app.crm.services.FileStorageService;
import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class OwnedFiles implements RecordOwnedData {

    private final JdbcTemplate jdbc;
    private final FileStorageService fileStorageService;

    @Override
    public void purge(UUID recordId) {
        // i file prima delle righe: dopo, il percorso su disco non lo sa più nessuno
        for (FileObject file : fileStorageService.listByRecord(recordId)) {
            try {
                Files.deleteIfExists(fileStorageService.resolveOnDisk(file));
            } catch (Exception ignored) {
                // un file già sparito dal disco non deve bloccare l'eliminazione
            }
        }
        jdbc.update("delete from file_object where record_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update file_object set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
