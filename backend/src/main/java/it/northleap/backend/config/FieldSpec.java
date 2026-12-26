package it.northleap.backend.config;

import it.northleap.backend.entities.FieldDef;
import it.northleap.backend.entities.FieldType;
import it.northleap.backend.entities.ObjectType;

import java.util.List;
import java.util.Map;

// un campo come lo crea il programma. Nella lista ci va solo se lo si chiede: con tutto acceso l'elenco dei preventivi
// aveva ventitré colonne, token del link compreso
public record FieldSpec(String key, String label, FieldType type, boolean required,
                        List<Map<String, Object>> options, Map<String, Object> config,
                        boolean hidden, boolean readonly, boolean showInList, String section, Object defaultValue) {

    public static FieldSpec of(String key, String label, FieldType type) {
        return new FieldSpec(key, label, type, false, null, null, false, false, false, null, null);
    }

    // uno stato parte dalla prima opzione: senza, il record nasce senza stato e sparisce dalla bacheca
    public static FieldSpec choice(String key, String label, FieldType type, List<Map<String, Object>> options) {
        Object first = type == FieldType.STATUS && !options.isEmpty() ? options.get(0).get("value") : null;
        return new FieldSpec(key, label, type, false, options, null, false, false, false, null, first);
    }

    public static FieldSpec relation(String key, String label, String target) {
        return new FieldSpec(key, label, FieldType.RELATION, false, null,
                Map.of("targetObject", target, "multiple", false), false, false, false, null, null);
    }

    public FieldSpec asRequired() {
        return new FieldSpec(key, label, type, true, options, config, hidden, readonly, showInList, section, defaultValue);
    }

    public FieldSpec asHidden() {
        return new FieldSpec(key, label, type, required, options, config, true, readonly, false, section, defaultValue);
    }

    public FieldSpec asReadonly() {
        return new FieldSpec(key, label, type, required, options, config, hidden, true, showInList, section, defaultValue);
    }

    public FieldSpec inList() {
        return new FieldSpec(key, label, type, required, options, config, hidden, readonly, true, section, defaultValue);
    }

    public FieldSpec inSection(String name) {
        return new FieldSpec(key, label, type, required, options, config, hidden, readonly, showInList, name, defaultValue);
    }

    public FieldSpec startingAt(Object value) {
        return new FieldSpec(key, label, type, required, options, config, hidden, readonly, showInList, section, value);
    }

    FieldDef toFieldDef(ObjectType type, int sortOrder) {
        FieldDef field = new FieldDef();
        field.setObjectType(type);
        field.setKey(key);
        field.setLabel(label);
        field.setType(this.type);
        field.setRequired(required);
        field.setSortOrder(sortOrder);
        field.setOptions(options);
        field.setConfig(config);
        field.setHidden(hidden);
        field.setReadonly(readonly);
        field.setShowInList(showInList);
        field.setSection(section);
        field.setDefaultValue(defaultValue);
        return field;
    }
}
