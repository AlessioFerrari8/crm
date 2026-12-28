package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
class OwnedNotes implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public void purge(UUID recordId) {
        jdbc.update("delete from record_note where record_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update record_note set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
