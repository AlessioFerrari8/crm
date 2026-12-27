package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
class OwnedLinks implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public void purge(UUID recordId) {
        jdbc.update("delete from record_link where source_id = ? or target_id = ?", recordId, recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        // un collegamento fra i due diventerebbe da un record a sé stesso
        jdbc.update("""
                delete from record_link
                where (source_id = ? and target_id = ?) or (source_id = ? and target_id = ?)
                """, winnerId, loserId, loserId, winnerId);
        move("source_id", "target_id", winnerId, loserId);
        move("target_id", "source_id", winnerId, loserId);
    }

    // il vincitore può avere già lo stesso collegamento: due uguali violano il vincolo di unicità
    private void move(String side, String other, UUID winnerId, UUID loserId) {
        jdbc.update("""
                delete from record_link l where l.%1$s = ?
                  and exists (select 1 from record_link w
                              where w.%1$s = ? and w.%2$s = l.%2$s and w.relation_key = l.relation_key)
                """.formatted(side, other), loserId, winnerId);
        jdbc.update("update record_link set %1$s = ? where %1$s = ?".formatted(side), winnerId, loserId);
    }
}
