package app.crm.repositories;

import app.crm.entities.FileObject;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface FileObjectRepository extends JpaRepository<FileObject, UUID> {

    List<FileObject> findByRecordIdOrderByCreatedAtDesc(UUID recordId);

    List<FileObject> findByActivityIdOrderByCreatedAt(UUID activityId);
}
