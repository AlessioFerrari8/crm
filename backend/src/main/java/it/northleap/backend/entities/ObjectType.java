package it.northleap.backend.entities;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// "order" è parola riservata in Postgres -> campo/colonna rinominati sortOrder/sort_order
@Entity
@Table(name = "object_type")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ObjectType {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String key;

    @Column(nullable = false)
    private String label;

    @Column(nullable = false)
    private String pluralLabel;

    private String icon;

    private String color;

    @Column(nullable = false)
    private boolean isSystem = false;

    @Column(nullable = false)
    private boolean isEnabled = true;

    // modulo pubblico di lead capture (/f/{key} + /api/public/forms/{key}): spento di default,
    // l'admin lo abilita per i tipi che vuole esporre (es. lead).
    // @ColumnDefault: senza, ddl-auto=update genera "ADD COLUMN ... NOT NULL" SENZA default e
    // l'ALTER fallisce sulle tabelle già popolate -> seeders in errore -> app in crash-loop
    // (successo davvero al primo deploy; il default Java new ObjectType() non finisce nel DDL)
    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean publicForm = false;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;

    @OneToMany(mappedBy = "objectType", fetch = FetchType.LAZY)
    @OrderBy("sortOrder ASC")
    private List<FieldDef> fields = new ArrayList<>();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ObjectType other)) return false;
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

    // numerazione automatica: se numberingField è valorizzato, alla creazione di un record
    // quel campo viene riempito con il progressivo. Null = nessuna numerazione (il caso di quasi tutti i moduli)
    // @ColumnDefault su tutte le not null: object_type è popolata, senza default l'alter di ddl-auto fallisce
    // e l'app va in crash-loop
    private String numberingField;

    private String numberingPrefix;

    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean numberingUseYear = false;

    @Column(nullable = false)
    @ColumnDefault("0")
    private int numberingPadding = 0;

    // separatore fra anno e progressivo: "2025-47" -> "-"
    @Column(nullable = false)
    @ColumnDefault("'-'")
    private String numberingSeparator = "-";

    // nomi per lingua: {it:{one,many}, en:{one,many}}. label e pluralLabel restano, e valgono dove manca la lingua
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Map<String, String>> labels;

    // il modulo che accende o spegne il tipo. Null = tipo dell'utente, fa modulo a sé
    @Column(length = 64)
    private String moduleKey;

    // gruppo del menu: customers, sales, work, money, stock, other. varchar controllato in Java (vedi ObjectSpec)
    @Column(length = 32)
    private String navGroup;

    // false = non sta nel menu, ma il tipo c'è e Impostazioni continua a elencarlo
    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean menuVisible = true;

    // cosa sa fare il tipo: lines (righe documento), party (ha un cliente), task (si fa e si chiude), printable (PDF)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<String> capabilities;

    // impostazioni del tipo, una chiave per funzione: calendar:{start,end,person} dice quali campi vanno in calendario
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> settings;

    // builtin (seed), custom (creato dall'utente), pack (da un pacchetto)
    @Column(nullable = false, length = 16)
    @ColumnDefault("'builtin'")
    private String origin = "builtin";

    // impronta di nomi, icona e colore dell'ultimo seed: se la riga non le somiglia più l'ha cambiata l'utente
    @JsonIgnore
    @Column(length = 64)
    private String seedHash;

}
