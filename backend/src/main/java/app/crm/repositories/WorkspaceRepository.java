package app.crm.repositories;

import app.crm.entities.Workspace;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface WorkspaceRepository extends JpaRepository<Workspace, UUID> {
    Optional<Workspace> findTopByOrderByCreatedAtAsc();

    // per chi legge e riscrive menu e configurazione: due insieme si mettono in fila
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Workspace w order by w.createdAt limit 1")
    Optional<Workspace> findForUpdate();

    // due onboarding nello stesso istante vedrebbero entrambi "nessun workspace", e nascerebbero due owner. Il secondo
    // aspetta qui che il primo finisca; il lock si libera da solo a fine transazione. Il numero è solo un nome
    @Query(value = "select 1 from pg_advisory_xact_lock(7042016)", nativeQuery = true)
    Integer lockOnboarding();
}
