package it.northleap.backend.config;

import it.northleap.backend.services.HashUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

// un tipo come lo crea il programma. I campi si scrivono una volta sola, e quello che riguarda il tipo intero (menu,
// colonne, sezioni) si aggiunge in coda: new ObjectSpec(...).menu("sales", "quotes").list("number", "company")
public record ObjectSpec(String key, String label, String plural, String icon, String color, List<FieldSpec> fields,
                         NumberingSpec numbering, String navGroup, String moduleKey, boolean menuVisible,
                         List<String> capabilities) {

    // oltre, la tabella non sta in uno schermo
    public static final int MAX_LIST_COLUMNS = 7;

    private static final Set<String> NAV_GROUPS = Set.of("customers", "sales", "work", "money", "stock", "other");
    private static final Set<String> CAPABILITIES = Set.of("lines", "party", "task", "printable");

    public ObjectSpec {
        if (!NAV_GROUPS.contains(navGroup)) throw new IllegalArgumentException(key + ": menu group " + navGroup);
        if (!CAPABILITIES.containsAll(capabilities)) throw new IllegalArgumentException(key + ": " + capabilities);
        if (fields.stream().filter(FieldSpec::showInList).count() > MAX_LIST_COLUMNS) {
            throw new IllegalArgumentException(key + ": more than " + MAX_LIST_COLUMNS + " list columns");
        }
    }

    public ObjectSpec(String key, String label, String plural, String icon, String color, List<FieldSpec> fields) {
        this(key, label, plural, icon, color, fields, null);
    }

    public ObjectSpec(String key, String label, String plural, String icon, String color, List<FieldSpec> fields,
                      NumberingSpec numbering) {
        this(key, label, plural, icon, color, fields, numbering, "other", null, true, List.of());
    }

    public ObjectSpec menu(String group, String module) {
        return new ObjectSpec(key, label, plural, icon, color, fields, numbering, group, module, menuVisible, capabilities);
    }

    // tipi di servizio, o che hanno già una pagina loro: fuori dal menu, non fuori dal programma
    public ObjectSpec offMenu() {
        return new ObjectSpec(key, label, plural, icon, color, fields, numbering, navGroup, moduleKey, false, capabilities);
    }

    public ObjectSpec can(String... what) {
        return new ObjectSpec(key, label, plural, icon, color, fields, numbering, navGroup, moduleKey, menuVisible,
                List.of(what));
    }

    public ObjectSpec list(String... keys) {
        return each(FieldSpec::inList, keys);
    }

    public ObjectSpec hide(String... keys) {
        return each(FieldSpec::asHidden, keys);
    }

    public ObjectSpec readonly(String... keys) {
        return each(FieldSpec::asReadonly, keys);
    }

    public ObjectSpec section(String name, String... keys) {
        return each(f -> f.inSection(name), keys);
    }

    public ObjectSpec with(List<FieldSpec> more) {
        List<FieldSpec> all = new ArrayList<>(fields);
        all.addAll(more);
        return withFields(all);
    }

    // vedi ObjectType.seedHash
    public String seedHash() {
        return seedHash(label, plural, icon, color);
    }

    public static String seedHash(String label, String plural, String icon, String color) {
        return HashUtil.sha256Hex(label + "\n" + plural + "\n" + icon + "\n" + color);
    }

    private ObjectSpec each(UnaryOperator<FieldSpec> change, String... keys) {
        List<String> wanted = Arrays.asList(keys);
        List<String> known = fields.stream().map(FieldSpec::key).toList();
        if (!known.containsAll(wanted)) throw new IllegalArgumentException(key + ": unknown field in " + wanted);
        return withFields(fields.stream().map(f -> wanted.contains(f.key()) ? change.apply(f) : f).toList());
    }

    private ObjectSpec withFields(List<FieldSpec> changed) {
        return new ObjectSpec(key, label, plural, icon, color, changed, numbering, navGroup, moduleKey, menuVisible,
                capabilities);
    }
}
