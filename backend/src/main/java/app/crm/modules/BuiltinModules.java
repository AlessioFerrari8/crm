package app.crm.modules;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class BuiltinModules {

    // quello che serve agli altri (IVA e prodotti nelle righe di un documento): sempre acceso, e non si elenca
    public static final String BASE = "base";

    // nell'ordine in cui si mostrano
    public static final List<BuiltinModule> ALL = List.of(
            new BuiltinModule("base", "other", List.of(), List.of(), true, true, false),
            new BuiltinModule("contacts", "sales", List.of("customers", "duplicates"), List.of(), true, true, false),
            new BuiltinModule("leads", "sales", List.of(), List.of("contacts"), false, false, false),
            new BuiltinModule("quotes", "sales", List.of(), List.of("contacts"), false, false, false),
            new BuiltinModule("contracts", "sales", List.of(), List.of("contacts"), false, false, false),
            new BuiltinModule("marketing", "sales", List.of("campaigns"), List.of("contacts"), false, false, false),
            new BuiltinModule("tasks", "work", List.of("calendar"), List.of(), false, true, false),
            new BuiltinModule("projects", "work", List.of(), List.of("tasks"), false, false, false),
            new BuiltinModule("service", "work", List.of(), List.of("contacts"), false, false, false),
            new BuiltinModule("support", "work", List.of(), List.of("contacts"), false, false, false),
            new BuiltinModule("stock", "work", List.of(), List.of(), false, false, false),
            new BuiltinModule("invoices", "money", List.of("e-invoices"), List.of("contacts"), false, false, false),
            new BuiltinModule("payments", "money", List.of(), List.of("invoices"), false, false, true),
            new BuiltinModule("accounting", "money", List.of(), List.of("payments"), false, false, true),
            new BuiltinModule("suppliers", "money", List.of(), List.of(), false, false, false),
            new BuiltinModule("channel_phone", "channels", List.of(), List.of("contacts"), false, true, true),
            new BuiltinModule("channel_meetings", "channels", List.of(), List.of("contacts"), false, true, true),
            new BuiltinModule("channel_email", "channels", List.of(), List.of("contacts"), false, true, false),
            new BuiltinModule("channel_whatsapp", "channels", List.of(), List.of("contacts"), false, true, true),
            new BuiltinModule("cards_sync", "channels", List.of(), List.of("contacts"), false, false, true),
            new BuiltinModule("documents", "other", List.of(), List.of(), false, false, false),
            new BuiltinModule("reports", "other", List.of("reports"), List.of(), false, true, false),
            new BuiltinModule("agents", "other", List.of(), List.of(), false, false, false)
    );

    private static final Map<String, BuiltinModule> BY_KEY = ALL.stream()
            .collect(Collectors.toMap(BuiltinModule::key, Function.identity()));

    private BuiltinModules() {
    }

    // null se non c'è
    public static BuiltinModule find(String key) {
        return BY_KEY.get(key);
    }
}
