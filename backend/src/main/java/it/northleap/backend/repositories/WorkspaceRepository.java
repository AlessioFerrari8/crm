package it.northleap.backend.repositories;

import it.northleap.backend.entities.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface WorkspaceRepository extends JpaRepository<Workspace, UUID> {
    Optional<Workspace> findTopByOrderByCreatedAtAsc();

    // due onboarding nello stesso istante vedrebbero entrambi "nessun workspace", e nascerebbero due owner. Il secondo
    // aspetta qui che il primo finisca; il lock si libera da solo a fine transazione. Il numero è solo un nome
    @Query(value = "select 1 from pg_advisory_xact_lock(7042016)", nativeQuery = true)
    Integer lockOnboarding();
}
