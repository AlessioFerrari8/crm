package app.crm.modules;

import java.util.List;

// quello che succederebbe confermando. on: i moduli accesi, fra quelli elencati. withoutInvoices: le fatture restano
// proposte spente perché bollo, ritenuta e cassa non sono ancora gestiti
public record SetupProposal(List<ModuleView> modules, List<String> on, List<Rename> names, MenuView menu,
                            boolean withoutInvoices) {

    // custom: il nome di adesso non è quello di serie del tipo, l'ha scelto l'utente
    public record Rename(String type, Names before, Names after, boolean custom) {
    }

    public record Names(String one, String many) {
    }
}
