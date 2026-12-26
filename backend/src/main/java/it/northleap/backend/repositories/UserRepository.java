package it.northleap.backend.repositories;

import it.northleap.backend.entities.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByVerificationTokenHash(String verificationTokenHash);

    // segna l'accesso solo se l'utente è ancora quello che si è autenticato: 0 righe = disattivato o token revocati nel
    // frattempo. Un UPDATE mirato, perché salvare l'entity intera riscriverebbe anche quelle due colonne
    @Modifying
    @Transactional
    @Query("update User u set u.lastLoginAt = :now where u.id = :id and u.isActive = true and u.tokenVersion = :version")
    int confirmLogin(@Param("id") UUID id, @Param("version") int version, @Param("now") Instant now);
}
