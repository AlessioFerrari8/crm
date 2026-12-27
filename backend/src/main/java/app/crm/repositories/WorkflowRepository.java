package app.crm.repositories;

import app.crm.entities.Workflow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface WorkflowRepository extends JpaRepository<Workflow, UUID> {
    List<Workflow> findAllByOrderByCreatedAtDesc();
    List<Workflow> findByIsActiveTrue();

    // solo questa colonna: un salvataggio intero riscriverebbe quello che l'utente sta modificando. Torna 0 se quella
    // scadenza l'ha già presa qualcun altro
    @Modifying
    @Transactional
    @Query("update Workflow w set w.lastRunAt = :now where w.id = :id and (w.lastRunAt is null or w.lastRunAt < :due)")
    int claimRun(@Param("id") UUID id, @Param("due") Instant due, @Param("now") Instant now);
}
