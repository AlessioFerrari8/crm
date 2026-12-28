package app.crm.modules;

import java.util.List;

/**
 * Un modulo di serie. I tipi non sono qui: ogni tipo dice il suo modulo in ObjectType.moduleKey. Nome e descrizione
 * stanno in messages/modules_*, con la chiave del modulo in fondo al codice.
 *
 * @param group     sales, work, money, channels, other
 * @param pages     id delle voci del menu
 * @param requires  i moduli senza cui questo non funziona
 * @param alwaysOn  non si spegne
 * @param onAtStart acceso su un'installazione nuova qualunque cosa risponda chi la configura
 * @param awaited   nascosto finché non c'è un ModuleReady
 */
public record BuiltinModule(String key, String group, List<String> pages, List<String> requires, boolean alwaysOn,
                            boolean onAtStart, boolean awaited) {
}
