package app.crm.repositories;

import app.crm.entities.WorkflowRun;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WorkflowRunRepository extends JpaRepository<WorkflowRun, UUID> {
    List<WorkflowRun> findTop20ByWorkflow_IdOrderByStartedAtDesc(UUID workflowId);

    // una volta sola, anche se qualcuno la rimette in coda mentre parte
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from WorkflowRun r join fetch r.workflow where r.id = :id and r.status = PENDING")
    Optional<WorkflowRun> lockPending(@Param("id") UUID id);

    @Query("select r.id from WorkflowRun r where r.status = PENDING and r.startedAt < :before order by r.startedAt")
    List<UUID> findPendingBefore(@Param("before") Instant before);

    @Modifying
    @Query("update WorkflowRun r set r.status = FAILED, r.job = null, r.error = :error, r.finishedAt = :now where r.status = RUNNING and r.startedAt < :before")
    int failInterrupted(@Param("before") Instant before, @Param("now") Instant now, @Param("error") String error);
}
