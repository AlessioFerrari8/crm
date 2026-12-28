package app.crm.dtos;

import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

// un tipo come lo legge il client, con i nomi già nella lingua della richiesta. I nomi tradotti non si scrivono mai
// sull'entità: dentro una transazione Hibernate salverebbe quello inglese al posto dell'italiano.
// Lo costruisce ObjectTypeViews. Le proprietà sono quelle dell'entità più hasRecords e sectionLabel
public record ObjectTypeView(
        UUID id, String key, String label, String pluralLabel, String icon, String color,
        boolean system, boolean enabled, boolean publicForm, int sortOrder, List<Field> fields,
        Instant createdAt, Instant updatedAt,
        String numberingField, String numberingPrefix, boolean numberingUseYear, int numberingPadding,
        String numberingSeparator,
        Map<String, Map<String, String>> labels, String moduleKey, String navGroup, boolean menuVisible,
        List<String> capabilities, Map<String, Object> settings, String origin, boolean hasRecords) {

    public record Field(
            UUID id, String key, String label, FieldType type, String description, String placeholder,
            boolean required, boolean unique, boolean indexed, boolean readonly, boolean hidden,
            boolean filterable, boolean sortable, boolean showInList, Object defaultValue,
            Float min, Float max, Float step, String pattern, String section, String sectionLabel, String width,
            int sortOrder, String icon, List<Map<String, Object>> options, Map<String, Object> config,
            Map<String, String> labels, Map<String, String> descriptions, String origin) {

        // section resta quella salvata, perché è ciò che la modifica del campo rimanda indietro; a schermo va sectionLabel
        static Field of(FieldDef f, String language, UnaryOperator<String> sectionName) {
            return new Field(f.getId(), f.getKey(), pick(f.getLabels(), language, f.getLabel()), f.getType(),
                    pick(f.getDescriptions(), language, f.getDescription()), f.getPlaceholder(),
                    f.isRequired(), f.isUnique(), f.isIndexed(), f.isReadonly(), f.isHidden(),
                    f.isFilterable(), f.isSortable(), f.isShowInList(), f.getDefaultValue(),
                    f.getMin(), f.getMax(), f.getStep(), f.getPattern(), f.getSection(),
                    f.getSection() == null ? null : sectionName.apply(f.getSection()), f.getWidth(),
                    f.getSortOrder(), f.getIcon(), translated(f.getOptions(), language), f.getConfig(),
                    f.getLabels(), f.getDescriptions(), f.getOrigin());
        }
    }

    public static ObjectTypeView of(ObjectType t, String language, UnaryOperator<String> sectionName, boolean hasRecords) {
        return new ObjectTypeView(t.getId(), t.getKey(), label(t, language),
                pluralLabel(t, language), t.getIcon(), t.getColor(),
                t.isSystem(), t.isEnabled(), t.isPublicForm(), t.getSortOrder(),
                t.getFields().stream().map(f -> Field.of(f, language, sectionName)).toList(),
                t.getCreatedAt(), t.getUpdatedAt(),
                t.getNumberingField(), t.getNumberingPrefix(), t.isNumberingUseYear(), t.getNumberingPadding(),
                t.getNumberingSeparator(),
                t.getLabels(), t.getModuleKey(), t.getNavGroup(), t.isMenuVisible(),
                t.getCapabilities(), t.getSettings(), t.getOrigin(), hasRecords);
    }

    public static String label(ObjectType t, String language) {
        return pick(t.getLabels() == null ? null : t.getLabels().get(language), "one", t.getLabel());
    }

    public static String pluralLabel(ObjectType t, String language) {
        return pick(t.getLabels() == null ? null : t.getLabels().get(language), "many", t.getPluralLabel());
    }

    // ogni opzione può avere i suoi labels {it, en}, come i campi
    private static List<Map<String, Object>> translated(List<Map<String, Object>> options, String language) {
        if (options == null) return null;
        return options.stream().map(option -> {
            if (!(option.get("labels") instanceof Map<?, ?> names) || !(names.get(language) instanceof String name)
                    || name.isBlank()) {
                return option;
            }
            Map<String, Object> copy = new LinkedHashMap<>(option);
            copy.put("label", name);
            return copy;
        }).toList();
    }

    private static String pick(Map<String, String> texts, String key, String fallback) {
        String text = texts == null ? null : texts.get(key);
        return text == null || text.isBlank() ? fallback : text;
    }
}
