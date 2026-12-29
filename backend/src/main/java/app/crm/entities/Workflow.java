package app.crm.entities;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Porting di Workflow (workflows.module.ts / schema.prisma, Fase 5, 05-WORKFLOW-ENGINE.md).
// Supporta sia il formato legacy lineare (trigger+conditions+actions[]) sia il formato a grafo
// (graph.nodes/edges) per l'editor visuale: se graph.nodes è popolato ha precedenza, altrimenti
// fallback al lineare (logica in WorkflowEngine, non qui).
@Entity
@Table(name = "workflow")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Workflow {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(nullable = false)
    private boolean isActive = true;

    // {type, objectKey?, cron?, field?} — Object generico, non JsonNode (vedi nota Jackson in CLAUDE.md)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> trigger;

    // albero AND/OR legacy: {all:[...]} o {any:[...]} o una singola regola {field,op,value}
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> conditions;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<Map<String, Object>> actions;

    // {nodes:[...], edges:[...]} per l'editor visuale a grafo, nullable
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> graph;

    // chi è per i seeder, qualunque nome abbia preso. Null = creato dall'utente
    @Column(length = 64)
    private String seedKey;

    // ultimo giro di un'automazione a orario. Null = mai partita
    private Instant lastRunAt;

    // codice del motivo per cui l'ha spenta il programma, fino a quando qualcuno la riaccende
    @JsonIgnore
    @Column(length = 64)
    private String offCode;

    // lo stesso motivo in parole, nella lingua di chi chiede: lo riempie WorkflowService
    @Transient
    private String offNotice;

    // codice dell'errore se l'orario è scritto male e l'automazione non partirà mai. Null = tutto a posto
    public String getCronError() {
        if (trigger == null || !"schedule".equals(trigger.get("type"))) return null;
        try {
            WorkflowCron.parse(trigger);
            return null;
        } catch (IllegalArgumentException e) {
            return "WORKFLOW_CRON_INVALID";
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Workflow other)) return false;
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
