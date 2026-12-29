package app.crm.timeline;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ActivityRepository extends JpaRepository<Activity, UUID> {

    Optional<Activity> findByIdAndIsDeletedFalse(UUID id);

    boolean existsByEventIdAndIsDeletedFalse(UUID eventId);
}
