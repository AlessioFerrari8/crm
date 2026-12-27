package it.northleap.backend.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

// un modulo acceso o spento. Nessuna riga vuol dire acceso: chi aggiorna non si ritrova niente di spento
@Entity
@Table(name = "module")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AppModule {

    @Id
    @Column(length = 64)
    private String key;

    @Column(nullable = false)
    private boolean enabled = true;

    // da dove viene: varchar e non enum, vedi DropEnumChecks
    @Column(length = 32)
    private String source;

    @Column(length = 32)
    private String version;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> manifest;

    @UpdateTimestamp
    private Instant updatedAt;
}
