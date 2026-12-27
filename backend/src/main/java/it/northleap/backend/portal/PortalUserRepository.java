package it.northleap.backend.portal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PortalUserRepository extends JpaRepository<PortalUser, UUID> {
    Optional<PortalUser> findByEmailIgnoreCase(String email);
    Optional<PortalUser> findByInviteTokenHash(String hash);
    List<PortalUser> findAllByOrderByCreatedAtDesc();

    @Modifying
    @Query("update PortalUser x set x.contactRecordId = :winnerId where x.contactRecordId = :loserId")
    void moveToContact(@Param("loserId") UUID loserId, @Param("winnerId") UUID winnerId);
}
