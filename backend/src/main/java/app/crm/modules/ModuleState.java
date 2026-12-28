package app.crm.modules;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// cosa è spento in questo momento, già risolto: un modulo è acceso solo se lo sono anche quelli che gli servono
record ModuleState(Set<String> offModules, Set<String> offTypes) {

    static ModuleState of(Set<String> switchedOff, List<TypeSwitch> types) {
        Map<String, Boolean> on = new HashMap<>();
        BuiltinModules.ALL.forEach(module -> resolve(module, switchedOff, on));
        Set<String> offModules = new HashSet<>();
        on.forEach((key, value) -> {
            if (!value) offModules.add(key);
        });

        Set<String> offTypes = new HashSet<>();
        for (TypeSwitch type : types) {
            // i tipi di base si possono togliere dal menu, ma le righe dei documenti li leggono lo stesso
            boolean hidden = !type.enabled() && !BuiltinModules.BASE.equals(type.moduleKey());
            if (hidden || offModules.contains(type.moduleKey())) offTypes.add(type.key());
        }
        return new ModuleState(Set.copyOf(offModules), Set.copyOf(offTypes));
    }

    private static boolean resolve(BuiltinModule module, Set<String> switchedOff, Map<String, Boolean> on) {
        Boolean known = on.get(module.key());
        if (known != null) return known;
        boolean value = module.alwaysOn() || !switchedOff.contains(module.key())
                && module.requires().stream().allMatch(key -> resolve(BuiltinModules.find(key), switchedOff, on));
        on.put(module.key(), value);
        return value;
    }
}
