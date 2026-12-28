package app.crm.modules;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

// Le risposte della configurazione guidata. Quello che manca non è ancora stato chiesto.
// invoicing: yes, no, later. modules: quelli spuntati a mano, null = quelli proposti. lastInvoice: l'ultima emessa
// quest'anno con un altro programma. names: anche i nomi del mestiere. renameTypes: quali tipi rinominare, senza = tutti
public record SetupAnswers(@Valid Company company, String trade, @Pattern(regexp = "yes|no|later") String invoicing,
                           Boolean stock, List<String> modules, @Min(0) @Max(999_998) Integer lastInvoice, Boolean names,
                           List<String> renameTypes) {

    public record Company(@NotBlank @Size(max = 100) String name, @Size(max = 20) String vatNumber,
                          @Size(max = 60) String city, @Pattern(regexp = "RF01|RF19") String fiscalRegime) {
    }
}
