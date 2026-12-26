package it.northleap.backend.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

// i cambi una tantum già fatti su questo database: li scrive DataMigrationRunner. L'entità serve a far creare la tabella
// a ddl-auto insieme alle altre
@Entity
@Table(name = "data_migration")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AppliedMigration {

    @Id
    @Column(length = 120)
    private String key;

    @Column(nullable = false)
    private Instant appliedAt;
}
