package app.crm.modules;

import java.util.List;

// una riga di Impostazioni > Moduli. records: quanti record vivi hanno i suoi tipi
public record ModuleView(String key, String name, String description, String group, List<String> types,
                         List<String> pages, List<String> requires, boolean enabled, boolean alwaysOn,
                         boolean onAtStart, long records) {
}
