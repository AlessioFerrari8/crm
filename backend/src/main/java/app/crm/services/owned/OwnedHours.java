package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
class OwnedHours implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public void purge(UUID recordId) {
        jdbc.update("delete from time_entry where record_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update time_entry set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
