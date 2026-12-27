package app.crm.modules;

import java.util.List;

// il menu dell'installazione: le voci in primo piano e quelle sotto "Altro", ognuna in ordine. Chi legge toglie quelle
// per cui non ha il permesso
public record MenuView(List<Entry> first, List<Entry> other) {

    // id: la chiave di un tipo o di una pagina. name è null per una pagina, che il nome lo ha già
    public record Entry(String id, String name) {
    }
}
