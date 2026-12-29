package app.crm.services.owned;

import app.crm.entities.FileObject;
import app.crm.services.FileStorageService;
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

// i file di un record o di un'attività che si eliminano per sempre: le righe subito, il disco solo a eliminazione confermata
@Slf4j
@Component
@RequiredArgsConstructor
class PurgedFiles {

    private final JdbcTemplate jdbc;
    private final FileStorageService fileStorageService;

    void delete(List<FileObject> files) {
        List<Path> onDisk = files.stream().map(fileStorageService::resolveOnDisk).toList();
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
        files.forEach(file -> jdbc.update("delete from file_object where id = ?", file.getId()));
    }
}
