package app.crm.services.owned;

import app.crm.services.FileStorageService;
import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
class OwnedFiles implements RecordOwnedData {

    private final JdbcTemplate jdbc;
    private final FileStorageService fileStorageService;
    private final PurgedFiles purgedFiles;

    @Override
    public void purge(UUID recordId) {
        purgedFiles.delete(fileStorageService.listByRecord(recordId));
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update file_object set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
