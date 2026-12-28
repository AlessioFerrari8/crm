package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

// come le campagne: il voto resta nella media del sondaggio, chi lo ha dato no
@Component
@RequiredArgsConstructor
class OwnedNpsAnswers implements RecordOwnedData {

    // record_id è obbligatorio
    private static final UUID NOBODY = new UUID(0, 0);

    private final JdbcTemplate jdbc;

    @Override
    public void purge(UUID recordId) {
        jdbc.update("delete from nps_response where record_id = ? and score is null", recordId);
        jdbc.update("""
                update nps_response set record_id = ?, token = cast(id as text), comment = null, remote_ip = null
                where record_id = ?
                """, NOBODY, recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        jdbc.update("update nps_response set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
