package app.crm.services.owned;

import app.crm.services.FileStorageService;
import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
class OwnedFiles implements RecordOwnedData {

    private final JdbcTemplate jdbc;
    private final FileStorageService fileStorageService;

    @Override
    public void purge(UUID recordId) {
        // i percorsi si leggono prima di togliere le righe; il disco si tocca solo a eliminazione confermata
        List<Path> onDisk = fileStorageService.listByRecord(recordId).stream().map(fileStorageService::resolveOnDisk).toList();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (Path path : onDisk) {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        log.warn("File of a purged record left on disk: {}", path, e);
                    }
                }
            }
        });
        jdbc.update("delete from file_object where record_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update file_object set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
