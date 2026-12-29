package app.crm.services.owned;

import app.crm.repositories.FileObjectRepository;
import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class OwnedActivities implements RecordOwnedData {

    private final JdbcTemplate jdbc;
    private final FileObjectRepository files;
    private final PurgedFiles purgedFiles;

    // un'attività che parla anche di altri record resta a loro; una che parlava solo di questo se ne va con testo e file
    @Override
    public void purge(UUID recordId) {
        List<UUID> orphans = jdbc.queryForList("""
                select l.activity_id from activity_link l where l.record_id = ?
                  and not exists (select 1 from activity_link o where o.activity_id = l.activity_id and o.record_id <> l.record_id)
                """, UUID.class, recordId);
        orphans.forEach(id -> purgedFiles.delete(files.findByActivityIdOrderByCreatedAt(id)));
        jdbc.update("delete from activity_link where record_id = ?", recordId);
        orphans.forEach(id -> jdbc.update("delete from activity where id = ?", id));
        jdbc.update("update activity set event_id = null where event_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        // un'attività che parla di tutti e due: resta un collegamento solo, principale se lo era uno dei due
        jdbc.update("""
                update activity_link w set role = 'main' from activity_link l
                where w.record_id = ? and l.record_id = ? and l.activity_id = w.activity_id and l.role = 'main'
                """, winnerId, loserId);
        jdbc.update("""
                delete from activity_link l where l.record_id = ?
                  and exists (select 1 from activity_link w where w.record_id = ? and w.activity_id = l.activity_id)
                """, loserId, winnerId);
        jdbc.update("update activity_link set record_id = ? where record_id = ?", winnerId, loserId);
        // due riunioni con un esito ciascuna: un evento ne tiene uno, l'altro resta come attività a sé
        jdbc.update("""
                update activity l set event_id = case when not exists (
                    select 1 from activity w where w.event_id = ? and not w.is_deleted) then cast(? as uuid) end
                where l.event_id = ?
                """, winnerId, winnerId, loserId);
    }
}
