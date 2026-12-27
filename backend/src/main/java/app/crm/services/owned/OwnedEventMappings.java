package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

// senza la riga giusta la prossima sincronizzazione cercherebbe un evento che non c'è più
@Component
@RequiredArgsConstructor
class OwnedEventMappings implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public void purge(UUID recordId) {
        jdbc.update("delete from event_mapping where record_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update event_mapping set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
