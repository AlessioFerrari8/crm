package app.crm.modules;

import java.util.List;
import java.util.Map;
import java.util.Set;

// un mestiere: i moduli che gli servono, le voci in primo piano e come chiama i tipi di serie, {it:{one,many}, en:{...}}.
// professional: fattura con cassa e ritenuta
public record TradePreset(String key, Set<String> modules, List<String> menu,
                          Map<String, Map<String, Map<String, String>>> names, boolean professional) {
}
