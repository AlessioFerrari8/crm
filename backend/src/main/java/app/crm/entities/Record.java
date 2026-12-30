package app.crm.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import tools.jackson.databind.annotation.JsonSerialize;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Entity generica del motore metadata-driven: i valori dei campi dinamici vivono in `data` (jsonb),
// la forma è descritta da FieldDef, non dallo schema SQL. Nome "Record" voluto (stesso nome del
// modello Prisma originale), non confligge con java.lang.Record essendo in package diverso.
@Entity
@Table(name = "record", indexes = {
        @Index(name = "idx_record_object_type_status", columnList = "object_type_id, status"),
        @Index(name = "idx_record_object_type_owner", columnList = "object_type_id, owner_id"),
        @Index(name = "idx_record_title", columnList = "title")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Record {

    // il token fa accettare il preventivo a chi lo conosce, l'IP è un dato del cliente: li usa solo il programma. Non
    // escono in nessuna risposta, e non ci si filtra né raggruppa: provando i valori si ricaverebbero lo stesso
    public static final Set<String> PRIVATE_KEYS = Set.of("acceptToken", "acceptIp");

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "object_type_id", nullable = false)
    private ObjectType objectType;

    @Column(nullable = false)
    private String title = "";

    private String status;

    @Column(name = "owner_id")
    private UUID ownerId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    @JsonSerialize(using = VisibleDataSerializer.class)
    private Map<String, Object> data;

    @Column(nullable = false)
    private boolean isDeleted = false;

    public Map<String, Object> visibleData() {
        return visible(data);
    }

    static Map<String, Object> visible(Map<String, Object> data) {
        if (data == null || PRIVATE_KEYS.stream().noneMatch(data::containsKey)) return data;
        Map<String, Object> rest = new LinkedHashMap<>(data);
        rest.keySet().removeAll(PRIVATE_KEYS);
        return rest;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Record other)) return false;
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;
}
