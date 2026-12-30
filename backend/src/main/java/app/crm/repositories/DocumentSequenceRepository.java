package app.crm.repositories;


import app.crm.entities.DocumentSequence;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface DocumentSequenceRepository extends JpaRepository<DocumentSequence, UUID> {

    // PESSIMISTIC_WRITE = SELECT ... FOR UPDATE: due richieste simultanee sullo stesso
    // (modulo, anno) si mettono in fila invece di leggere lo stesso valore e produrre
    // due documenti con lo stesso numero
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DocumentSequence> findByObjectKeyAndYear(String objectKey, int year);

    // senza lock, per chi guarda soltanto
    Optional<DocumentSequence> findOneByObjectKeyAndYear(String objectKey, int year);

    boolean existsByObjectKey(String objectKey);

    @Modifying
    @Query(value = "insert into document_sequence (id, object_key, year, counter) values (:id, :key, :year, 0) "
            + "on conflict (object_key, year) do nothing", nativeQuery = true)
    void insertIfMissing(UUID id, String key, int year);

    // il numero più alto scritto nei documenti che cominciano con questo prefisso; start è dove iniziano le cifre
    @Query(value = "select coalesce(max(cast(substr(data ->> :field, :start) as bigint)), 0) from record "
            + "where object_type_id = :type and starts_with(data ->> :field, :prefix) "
            + "and substr(data ->> :field, :start) ~ '^[0-9]{1,9}$'", nativeQuery = true)
    long highestWritten(UUID type, String field, String prefix, int start);

    // i numeri già scritti nei documenti da from in poi, in ordine. Il case tiene la conversione dopo il controllo
    @Query(value = "select n from (select case when substr(data ->> :field, :start) ~ '^[0-9]{1,9}$' "
            + "then cast(substr(data ->> :field, :start) as bigint) end as n from record "
            + "where object_type_id = :type and starts_with(data ->> :field, :prefix)) written "
            + "where n >= :from order by n", nativeQuery = true)
    List<Long> writtenFrom(UUID type, String field, String prefix, int start, long from);
}
