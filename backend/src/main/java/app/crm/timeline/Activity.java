package app.crm.timeline;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

// Un contatto con il cliente: email, chiamata, riunione, messaggio. I record di cui parla stanno in ActivityLink.
// I valori ammessi li controlla ActivityService, quelli dei campi a scelta sono elencati lì
@Entity
@Table(name = "activity", indexes = @Index(name = "idx_activity_occurred", columnList = "occurred_at desc, id desc"))
@Getter
@Setter
@NoArgsConstructor
public class Activity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 20)
    private String kind;

    // in, out
    @Column(length = 3)
    private String direction;

    @Column(length = 20)
    private String channel;

    private String subject;

    @Column(columnDefinition = "text")
    private String bodyText;

    @Column(columnDefinition = "text")
    private String bodyHtml;

    @Column(nullable = false)
    private Instant occurredAt;

    private Integer durationMin;

    @Column(length = 20)
    private String outcome;

    // done, oppure lo stato di un'email in partenza: queued, sent, failed
    @Column(nullable = false, length = 12)
    @ColumnDefault("'done'")
    private String status = "done";

    // manual, mailbox, api, import
    @Column(nullable = false, length = 20)
    private String source;

    private UUID authorId;

    private String authorName;

    // l'evento del calendario di cui questa attività è l'esito
    private UUID eventId;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean isDeleted = false;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Activity other)) return false;
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
