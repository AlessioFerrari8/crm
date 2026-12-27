package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

// GDPR 8.4: la riga della campagna resta per le statistiche, ma non dice più chi era
@Component
@RequiredArgsConstructor
class OwnedCampaigns implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public void purge(UUID recordId) {
        jdbc.update("update campaign_recipient set email = null, token = null, record_id = null where record_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update campaign_recipient set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
