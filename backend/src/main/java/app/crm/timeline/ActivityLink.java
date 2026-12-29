package app.crm.timeline;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// Un record di cui parla un'attività. activityId e recordId sono soft FK, come in RecordNote
@Entity
@Table(name = "activity_link",
        uniqueConstraints = @UniqueConstraint(name = "uq_activity_link", columnNames = {"activity_id", "record_id"}),
        indexes = @Index(name = "idx_activity_link_record", columnList = "record_id"))
@Getter
@Setter
@NoArgsConstructor
public class ActivityLink {

    public static final String MAIN = "main";
    public static final String PARTICIPANT = "participant";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID activityId;

    @Column(nullable = false)
    private UUID recordId;

    @Column(nullable = false, length = 12)
    private String role;

    public ActivityLink(UUID activityId, UUID recordId, String role) {
        this.activityId = activityId;
        this.recordId = recordId;
        this.role = role;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ActivityLink other)) return false;
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
