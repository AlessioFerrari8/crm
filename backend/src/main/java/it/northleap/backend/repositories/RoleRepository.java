package it.northleap.backend.repositories;

import it.northleap.backend.entities.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;

@Repository
public interface RoleRepository extends JpaRepository<Role, UUID> {
    Optional<Role> findByKey(String key);

    // SELECT ... FOR UPDATE, vedi RoleGuard.assertNotLastOwner
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Role r where r.key = :key")
    Optional<Role> findForUpdate(@Param("key") String key);
}
