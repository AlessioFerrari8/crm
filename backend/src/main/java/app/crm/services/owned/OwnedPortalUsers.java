package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

// il cliente del portale segue il suo contatto, altrimenti entra e non trova più niente
@Component
@RequiredArgsConstructor
class OwnedPortalUsers implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public void purge(UUID recordId) {
        jdbc.update("delete from portal_user where contact_record_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update portal_user set contact_record_id = ? where contact_record_id = ?", winnerId, loserId);
    }
}
