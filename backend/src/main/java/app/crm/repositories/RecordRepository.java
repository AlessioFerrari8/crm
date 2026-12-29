package app.crm.repositories;

import app.crm.entities.Record;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;

@Repository
public interface RecordRepository extends JpaRepository<Record, UUID> {
    Optional<Record> findByIdAndIsDeletedFalse(UUID id);

    // con il tipo già letto, per chi usa il record fuori dalla transazione
    @EntityGraph(attributePaths = "objectType")
    Optional<Record> findWithTypeById(UUID id);

    // una pagina di un tipo, dall'ultimo id letto in poi
    @Query("select r from Record r where r.objectType.id = :type and r.isDeleted = false and r.id > :after order by r.id")
    List<Record> findPageAfter(@Param("type") UUID type, @Param("after") UUID after, Limit limit);

    // quello che un'automazione ha già creato per la stessa scadenza dello stesso record, anche se è fatto o nel cestino.
    // action: quale delle azioni che creano promemoria o attività. Chi è nato prima di saperlo vale per tutte
    // except: gli id da non contare
    @Query(value = """
            select exists (select 1 from record r
                where r.object_type_id = :type and r.id not in (:except)
                and r.data->>'sourceWorkflow' = :workflow and r.data->>'sourceObject' = :object
                and r.data->>'sourceId' = :source and r.data->>'sourceDue' = :due
                and coalesce(r.data->>'sourceAction', :action) = :action)
            """, nativeQuery = true)
    boolean existsFromWorkflow(@Param("type") UUID type, @Param("workflow") String workflow, @Param("object") String object,
                               @Param("source") String source, @Param("due") String due, @Param("action") String action, @Param("except") Collection<UUID> except);

    // SELECT ... FOR UPDATE in ordine di id, così due richieste sulle stesse righe si aspettano invece di incrociarsi
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Record r where r.id in :ids order by r.id")
    List<Record> lockAll(@Param("ids") Collection<UUID> ids);

    // I record di un tipo collegati a un contatto o alla sua azienda. jsonb_exists e non l'operatore ?, che in una
    // query JDBC viene preso per un parametro posizionale
    @Query(value = """
            select r.* from record r
                where r.object_type_id in (:types) and r.is_deleted = false
                and (r.data->>'contact' = :contact or jsonb_exists(coalesce(r.data->'contact', '[]'::jsonb), :contact)
                    or (:company is not null and (r.data->>'company' = :company
                        or jsonb_exists(coalesce(r.data->'company', '[]'::jsonb), :company))))
                order by r.created_at desc
                limit 200
               """, nativeQuery = true)
    List<Record> findForPortal(@Param("types") List<UUID> types, @Param("contact") String contact,
                                       @Param("company") String company);


    List<Record> findByIdInAndObjectType_IdAndIsDeletedFalse(List<UUID> ids, UUID objectTypeId);
    List<Record> findByObjectType_IdAndIsDeletedFalse(UUID objectTypeId);
    // record che citano l'id passato dentro il proprio `data` (campi di tipo reference).
    // Il confronto è sul jsonb serializzato a testo: grezzo, ma un UUID non genera falsi
    // positivi e così prende anche gli id dentro le liste
    @Query(value = """
            select * from record
            where is_deleted = false
              and data::text like concat('%', :id, '%')
            """, nativeQuery = true)
    List<Record> findAllReferencing(@Param("id") String id);

    // projection: Spring Data la implementa da sola
    // revisioni DIRETTE di un preventivo: la regex chiude su [0-9]+$ apposta, un LIKE
    // 'prefix%' conterebbe anche le revisioni annidate (2025-13_2_2 inizia per "2025-13_")
    // e il progressivo salterebbe
    // anche quelle nel cestino: senza, cancellarne una farebbe ripetere il numero alla successiva
    @Query(value = """
              select count(*) from record
              where object_type_id = :objectTypeId
                and starts_with(data->>'number', :prefix)
                and substr(data->>'number', length(cast(:prefix as text)) + 1) ~ '^[0-9]+$'
              """, nativeQuery = true)
    long countRevisionsOf(@Param("objectTypeId") UUID objectTypeId,
                          @Param("prefix") String prefix);

    Optional<Record> findFirstByObjectType_KeyAndIsDeletedFalseOrderByCreatedAtDesc(String key);
}
