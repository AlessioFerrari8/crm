package app.crm.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "workspace")
// menu, configurazione e dati fiscali si salvano da pagine diverse: ognuna scrive solo le sue colonne
@DynamicUpdate
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Workspace {

    // chiave
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String brandColor = "#0A84FF";

    private String logoUrl;

    // link pubblico di prenotazione Cal.com (es. https://cal.com/tuonome): mostrato nella pagina
    // Calendario come embed per fissare appuntamenti con persone esterne
    private String calcomUrl;

    @Column(nullable = false)
    private boolean onboarded = false;

    // quando è finita la configurazione guidata. Null = ancora da fare
    private Instant setupDoneAt;

    // nata con la configurazione guidata. Quelle di prima hanno false, e il loro menu cambia solo se lo chiedono
    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean newInstallation = false;

    // il mestiere scelto, una chiave di TradePresets
    @Column(length = 32)
    private String trade;

    // le voci in primo piano, in ordine: chiavi di tipi e di pagine. Il resto di quello che è acceso sta sotto "Altro"
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<String> menu;

    // i "Primi passi" nascosti per sempre
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<String> hiddenSteps;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Workspace other)) return false;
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

    // dati fiscali di chi emette i documenti: intestazione del pdf e blocco cedente prestatore della fattura
    // elettronica. Stringhe e non un entità a parte, il workspace è uno solo
    @Column(name = "legal_name")
    private String legalName; // se null si stampa name

    @Column(name = "vat_number", length = 20)
    private String vatNumber; // IT + 11 cifre

    @Column(name = "tax_code", length = 20)
    private String taxCode;

    @Column(columnDefinition = "text")
    private String address; // multiriga, si stampa così com'é

    @Column(name = "contact_line")
    private String contactLine; // "tel. 0464 .... - info@.... - www...."

    // sede separata in pezzi: la fattura elettronica li vuole distinti, `address` resta per il PDF
    @Column(name = "fiscal_regime", length = 4)
    private String fiscalRegime = "RF01"; // ordinario

    private String street; // via e numero civico

    @Column(name = "zip_code", length = 5)
    private String zipCode;

    private String city;

    @Column(length = 2)
    private String province; // sigla, maiuscola

    @Column(name = "country_code", length = 2)
    private String countryCode = "IT";



}
