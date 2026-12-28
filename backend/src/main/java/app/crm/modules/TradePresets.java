package app.crm.modules;

import java.util.List;
import java.util.Map;
import java.util.Set;

// Le voci sono chiavi di tipi o di pagine. Quelle di un modulo spento, o di una pagina che ancora non c'è (due-dates,
// stock), si saltano e non si sostituiscono: compaiono al loro posto quando il modulo le dichiara
public final class TradePresets {

    public static final String OTHER = "other";

    // nell'ordine in cui si mostrano
    public static final List<TradePreset> ALL = List.of(
            new TradePreset("installers", Set.of("quotes", "service"),
                    List.of("customers", "quote", "visit_report", "asset", "invoice", "task"),
                    Map.of("visit_report", names("Intervento", "Interventi", "Job", "Jobs"),
                            "asset", names("Impianto", "Impianti", "System", "Systems")), false),
            new TradePreset("workshop", Set.of("quotes", "service"),
                    List.of("customers", "asset", "visit_report", "quote", "invoice", "task"),
                    Map.of("asset", names("Veicolo", "Veicoli", "Vehicle", "Vehicles"),
                            "visit_report", names("Lavorazione", "Lavorazioni", "Repair", "Repairs")), false),
            new TradePreset("studio", Set.of("projects", "contracts"),
                    List.of("customers", "project", "contract", "invoice", "due-dates", "task"),
                    Map.of("project", names("Pratica", "Pratiche", "Case", "Cases"),
                            "contract", names("Incarico", "Incarichi", "Engagement", "Engagements")), true),
            new TradePreset("shop", Set.of("quotes"),
                    List.of("customers", "sales_order", "product", "stock", "invoice", "task"),
                    Map.of("sales_order", names("Ordine", "Ordini", "Order", "Orders")), false),
            new TradePreset("gym", Set.of("contracts"),
                    List.of("customers", "subscription", "invoice", "due-dates", "calendar", "task"),
                    Map.of("subscription", names("Iscrizione", "Iscrizioni", "Membership", "Memberships")), false),
            new TradePreset("agency", Set.of("leads", "quotes", "projects"),
                    List.of("customers", "opportunity", "quote", "project", "invoice", "task"), Map.of(), false),
            new TradePreset(OTHER, Set.of("leads", "quotes"),
                    List.of("customers", "opportunity", "quote", "invoice", "task", "calendar"), Map.of(), false)
    );

    private TradePresets() {
    }

    // null se non c'è
    public static TradePreset find(String key) {
        return ALL.stream().filter(t -> t.key().equals(key)).findFirst().orElse(null);
    }

    private static Map<String, Map<String, String>> names(String one, String many, String oneEn, String manyEn) {
        return Map.of("it", Map.of("one", one, "many", many), "en", Map.of("one", oneEn, "many", manyEn));
    }
}
