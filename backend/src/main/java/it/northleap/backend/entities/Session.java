package it.northleap.backend.entities;


import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "session")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Session {

    // chiave
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // fk del user con relazione N:1
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, unique = true)
    private String refreshHash;

    private String userAgent;

    private String ip;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant revokedAt;

    // valorizzato solo quando a chiudere la sessione è stato un refresh: distingue "token già usato" da "logout o revoca".
    // Queste due colonne sono nate dopo la tabella: null nelle righe vecchie
    @Column(name = "rotated_at")
    private Instant rotatedAt;

    // il login da cui discende: ogni refresh crea una riga nuova con la stessa famiglia
    @Column(name = "family_id")
    private UUID familyId;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Session other)) return false;
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

}
