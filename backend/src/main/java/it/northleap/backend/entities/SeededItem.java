package it.northleap.backend.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

// quello che i seeder hanno già creato una volta (vedi SeedLedger): ciò che è qui e manca dalla sua tabella l'ha
// cancellato l'utente, e non torna
@Entity
@Table(name = "seeded_item")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SeededItem {

    @Id
    @Column(length = 200)
    private String key;

    @Column(nullable = false)
    private Instant seededAt;
}
