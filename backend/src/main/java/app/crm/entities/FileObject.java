package app.crm.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

// Porting di FileObject (files.module.ts, Fase 6, 04-RESTO-MODULI.md). uploadedBy/recordId
// sono UUID semplici (non relazioni JPA), stesso pattern già usato per Record.ownerId e
// Notification.userId - FK "soft", mai navigate.
@Entity
@Table(name = "file_object", indexes = {
        @Index(name = "idx_file_object_record", columnList = "record_id"),
        @Index(name = "idx_file_object_activity", columnList = "activity_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class FileObject {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String filename;

    @Column(nullable = false)
    private String mime;

    @Column(nullable = false)
    private long size;

    // nome randomizzato su disco, non il path completo
    @Column(nullable = false)
    private String path;

    @Column(name = "uploaded_by")
    private UUID uploadedBy;

    @Column(name = "record_id")
    private UUID recordId;

    // il file di un'attività (l'allegato di un'email, la foto di una riunione): non ha un recordId, e lo legge chi legge lei
    private UUID activityId;

    // il portale mostra al cliente solo i file marcati così, come le note. Default false anche nel database: gli allegati
    // che c'erano già restano interni finché qualcuno non li condivide
    @Column(name = "customer_visible", nullable = false)
    @ColumnDefault("false")
    private boolean customerVisible = false;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FileObject other)) return false;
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
