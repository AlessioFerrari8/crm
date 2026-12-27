package it.northleap.backend.repositories;

import it.northleap.backend.entities.FileObject;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface FileObjectRepository extends JpaRepository<FileObject, UUID> {

    List<FileObject> findByRecordIdOrderByCreatedAtDesc(UUID recordId);

    @Modifying
    @Query("update FileObject x set x.recordId = :winnerId where x.recordId = :loserId")
    void moveToRecord(@Param("loserId") UUID loserId, @Param("winnerId") UUID winnerId);
}
