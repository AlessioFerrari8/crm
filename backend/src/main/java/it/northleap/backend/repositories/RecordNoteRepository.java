package it.northleap.backend.repositories;

import it.northleap.backend.entities.RecordNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RecordNoteRepository extends JpaRepository<RecordNote, UUID> {
    List<RecordNote> findByRecordIdOrderByCreatedAtDesc(UUID recordId);

    // quello che un cliente legge di un ticket, dal più vecchio: le note marcate per lui e quelle che ha scritto lui, anche
    // se non hanno il segno
    @Query("""
            select n from RecordNote n
                where n.recordId = :recordId and (n.customerVisible = true or n.authorId = :portalUserId)
                order by n.createdAt asc
            """)
    List<RecordNote> findForPortal(@Param("recordId") UUID recordId, @Param("portalUserId") UUID portalUserId);
}
