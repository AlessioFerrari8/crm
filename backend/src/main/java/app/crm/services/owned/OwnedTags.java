package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
class OwnedTags implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public void purge(UUID recordId) {
        jdbc.update("delete from record_tag where record_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        // un'etichetta che il vincitore ha già non si raddoppia
        jdbc.update("""
                delete from record_tag l where l.record_id = ?
                  and exists (select 1 from record_tag w where w.record_id = ? and w.tag_id = l.tag_id)
                """, loserId, winnerId);
        jdbc.update("update record_tag set record_id = ? where record_id = ?", winnerId, loserId);
    }
}
