package app.crm.services;

import app.crm.modules.ModuleService;
import lombok.RequiredArgsConstructor;
import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.exceptions.RecordValidationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// Porting di record-validator.ts: valida/normalizza il payload `data` di un Record contro i
// FieldDef del suo ObjectType. Lavora su Object/instanceof invece che su tipi forti perché la
// "forma" del JSON dipende dai FieldDef, che sono dinamici per definizione (vedi 03-MOTORE-DINAMICO.md).
@Service
@RequiredArgsConstructor
public class RecordValidator {

    private final ModuleService moduleService;

    private static final List<String> TITLE_KEYS = List.of("title", "name", "subject", "number");

    public Map<String, Object> validate(List<FieldDef> fields, Map<String, Object> rawData) {
        return validate(fields, rawData, true);
    }

    // il valore predefinito è per i record nuovi. Su uno che c'è già riempirebbe campi lasciati vuoti apposta: una fattura
    // senza stato diventava una bozza, e usciva dal fatturato, a chi aggiungeva una nota
    public Map<String, Object> validate(List<FieldDef> fields, Map<String, Object> rawData, boolean creating) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (FieldDef f : fields) {
            Object v = rawData.get(f.getKey());
            if (isEmpty(v) && f.getDefaultValue() != null && (creating || f.isRequired())) {
                v = f.getDefaultValue();
            }
            if (isEmpty(v)) {
                if (f.isRequired() && !pointsToOff(f)) {
                    throw new RecordValidationException("FIELD_VALUE_REQUIRED", f);
                }
                continue;
            }
            out.put(f.getKey(), coerce(f, v));
        }
        return out;
    }

    // il modulo non mostra un campo che collega a un tipo spento: non lo si può pretendere
    private boolean pointsToOff(FieldDef f) {
        return (f.getType() == FieldType.RELATION || f.getType() == FieldType.LOOKUP) && f.getConfig() != null
                && f.getConfig().get("targetObject") instanceof String target && !moduleService.isTypeEnabled(target);
    }

    public String deriveTitle(List<FieldDef> fields, Map<String, Object> data) {
        for (String key : TITLE_KEYS) {
            Object val = data.get(key);
            if (!isEmpty(val)) {
                return String.valueOf(val);
            }
        }
        // prima del primo campo di testo, che in un contatto è il nome: dieci "Marco" in un elenco non dicono chi è chi
        String person = personName(data);
        if (!person.isBlank()) {
            return person;
        }
        for (FieldDef f : fields) {
            if ((f.getType() == FieldType.TEXT || f.getType() == FieldType.VARCHAR)) {
                Object val = data.get(f.getKey());
                if (!isEmpty(val)) {
                    return String.valueOf(val);
                }
            }
        }
        return "Senza titolo";
    }

    private String personName(Map<String, Object> data) {
        return Stream.of(data.get("firstName"), data.get("lastName"))
                .filter(v -> !isEmpty(v))
                .map(v -> String.valueOf(v).strip())
                .collect(Collectors.joining(" "));
    }

    public String deriveStatus(List<FieldDef> fields, Map<String, Object> data) {
        return RecordStatus.field(fields).map(f -> data.get(f.getKey())).map(String::valueOf).orElse(null);
    }

    // lo stesso valore, anche scritto in un altro modo: "1.234,56" e 1234.56, un campo vuoto e uno che non c'è
    boolean sameValue(FieldDef f, Object stored, Object valid) {
        if (isEmpty(stored) || isEmpty(valid)) return isEmpty(stored) && isEmpty(valid);
        if (ConditionEvaluator.sameValue(stored, valid)) return true;
        try {
            return ConditionEvaluator.sameValue(coerce(f, stored), valid);
        } catch (RecordValidationException e) {
            return false;
        }
    }

    private boolean isEmpty(Object v) {
        return v == null || (v instanceof String s && s.isEmpty());
    }

    private Object coerce(FieldDef f, Object v) {
        return switch (f.getType()) {
            case TEXT, VARCHAR, LONGTEXT, RICHTEXT, PHONE, ICON -> str(f, v);
            case COLOR -> coerceColor(f, v);
            case CURRENCY -> money(f, v);
            case NUMBER, DECIMAL, FLOAT, PERCENT, DURATION, RATING -> num(f, v);
            case INTEGER, BIGINT, AUTONUMBER, TIMESTAMP -> integerNum(f, v);
            case BOOLEAN -> coerceBoolean(v);
            case EMAIL -> coerceEmail(f, v);
            case URL, IMAGE -> coerceUrl(f, v);
            case SELECT, STATUS -> coerceSelect(f, v);
            case MULTISELECT, TAGS -> coerceList(v);
            case RELATION, LOOKUP -> coerceRelation(f, v);
            case DATE, DATETIME, TIME -> coerceDate(f, v);
            case GEO -> coerceGeo(f, v);
            case ADDRESS, JSON -> v;
            default -> v;
        };
    }

    // l'importo come lo scrive una persona ("1.234,56", "€ 90") o un programma (1234.56), con almeno due decimali. Fino
    // a quattro come nelle righe dei documenti: una vite costa 0,0125. Mai double: 0.1 + 0.2 non fa 0.3, e una fattura lo
    // stampa
    private BigDecimal money(FieldDef f, Object v) {
        BigDecimal n = bounded(f, parseNumber(f, v, true)).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros();
        return n.scale() < 2 ? n.setScale(2) : n;
    }

    private Double num(FieldDef f, Object v) {
        return bounded(f, parseNumber(f, v, false)).doubleValue();
    }

    private Long integerNum(FieldDef f, Object v) {
        BigDecimal n = parseNumber(f, v, false);
        if (n.stripTrailingZeros().scale() > 0) {
            throw new RecordValidationException("FIELD_VALUE_NOT_INTEGER", f);
        }
        return bounded(f, n).longValue();
    }

    private BigDecimal bounded(FieldDef f, BigDecimal n) {
        if (f.getMin() != null && n.compareTo(new BigDecimal(f.getMin().toString())) < 0) {
            throw new RecordValidationException("FIELD_VALUE_TOO_SMALL", f, limit(f.getMin()));
        }
        if (f.getMax() != null && n.compareTo(new BigDecimal(f.getMax().toString())) > 0) {
            throw new RecordValidationException("FIELD_VALUE_TOO_BIG", f, limit(f.getMax()));
        }
        return n;
    }

    // 10 e non 10.0
    private static Map<String, Object> limit(Number n) {
        return Map.of("limit", new BigDecimal(n.toString()).stripTrailingZeros().toPlainString());
    }

    private BigDecimal parseNumber(FieldDef f, Object v, boolean money) {
        try {
            BigDecimal n = new BigDecimal(v instanceof Number ? v.toString() : plainNumber(String.valueOf(v), money));
            // oltre non sta né in numeric(19,2) né in un long, e "1e999999999" riempirebbe la memoria all'arrotondamento
            long integerDigits = (long) n.precision() - n.scale();
            if (integerDigits <= (money ? 17 : 18) && n.scale() <= 30) {
                return n;
            }
        } catch (NumberFormatException ignored) {
            // stesso esito di un numero troppo grande
        }
        throw new RecordValidationException("FIELD_VALUE_NOT_NUMBER", f);
    }

    // riporta a 1234.56 i modi in cui una persona scrive un numero. Le migliaia valgono solo a gruppi di tre: una data
    // finita nella colonna sbagliata di un file ("01.02.2026") deve restare un errore, non diventare un milione
    private String plainNumber(String raw, boolean money) {
        String s = raw.replaceAll(money ? "[\\h'€]" : "[\\h']", "");
        if (s.matches("[+-]?[1-9]\\d{0,2}(\\.\\d{3})+,\\d+") || s.matches("[+-]?[1-9]\\d{0,2}(\\.\\d{3}){2,}")) {
            return s.replace(".", "").replace(',', '.');
        }
        if (s.matches("[+-]?[1-9]\\d{0,2}(,\\d{3})+\\.\\d+") || s.matches("[+-]?[1-9]\\d{0,2}(,\\d{3}){2,}")) {
            return s.replace(",", "");
        }
        // un punto solo e tre cifre: in un importo sono migliaia (1.234 euro), in un peso o in una quantità decimali
        if (money && s.matches("[+-]?[1-9]\\d{0,2}\\.\\d{3}")) {
            return s.replace(".", "");
        }
        return s.matches("[+-]?\\d+,\\d+") ? s.replace(',', '.') : s;
    }

    private String str(FieldDef f, Object v) {
        String s = String.valueOf(v);
        if (f.getMin() != null && s.length() < f.getMin()) {
            throw new RecordValidationException("FIELD_VALUE_TOO_SHORT", f, limit(f.getMin()));
        }
        if (f.getMax() != null && s.length() > f.getMax()) {
            throw new RecordValidationException("FIELD_VALUE_TOO_LONG", f, limit(f.getMax()));
        }
        // SafeRegex: match con deadline, una regex admin patologica (ReDoS) non blocca il thread
        if (f.getPattern() != null && !SafeRegex.find(f.getPattern(), s)) {
            throw new RecordValidationException("FIELD_VALUE_BAD_FORMAT", f);
        }
        return s;
    }

    private String coerceColor(FieldDef f, Object v) {
        String s = String.valueOf(v);
        if (!s.matches("^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")) {
            throw new RecordValidationException("FIELD_VALUE_NOT_COLOR", f);
        }
        return s;
    }

    private Boolean coerceBoolean(Object v) {
        if (v instanceof String s) {
            return s.equals("true") || s.equals("1");
        }
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Number n) {
            return n.doubleValue() != 0;
        }
        return v != null;
    }

    private String coerceEmail(FieldDef f, Object v) {
        String s = String.valueOf(v);
        if (!s.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new RecordValidationException("FIELD_VALUE_NOT_EMAIL", f);
        }
        return s.toLowerCase();
    }

    private String coerceUrl(FieldDef f, Object v) {
        String s = String.valueOf(v);
        try {
            URI uri = new URI(s);
            if (!uri.isAbsolute()) {
                throw new URISyntaxException(s, "manca lo schema");
            }
        } catch (URISyntaxException e) {
            throw new RecordValidationException("FIELD_VALUE_NOT_URL", f);
        }
        return s;
    }

    private Object coerceSelect(FieldDef f, Object v) {
        List<Map<String, Object>> opts = f.getOptions();
        if (opts != null && !opts.isEmpty()) {
            boolean found = opts.stream()
                    .anyMatch(opt -> String.valueOf(opt.get("value")).equals(String.valueOf(v)));
            if (!found) {
                throw new RecordValidationException("FIELD_VALUE_NOT_ALLOWED", f);
            }
        }
        return v;
    }

    private List<?> coerceList(Object v) {
        return (v instanceof List<?> list) ? list : List.of(v);
    }

    private Object coerceRelation(FieldDef f, Object v) {
        Map<String, Object> config = f.getConfig();
        boolean multiple = config != null && Boolean.TRUE.equals(config.get("multiple"));
        if (multiple) {
            return (v instanceof List<?> list) ? list : List.of(v);
        }
        if (v instanceof List<?> list) {
            return list.isEmpty() ? null : list.get(0);
        }
        return v;
    }

    private Object coerceDate(FieldDef f, Object v) {
        String s = String.valueOf(v);
        try {
            return switch (f.getType()) {
                case DATE -> LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s).toString();
                case TIME -> LocalTime.parse(s).toString();
                default -> parseDateTime(s);
            };
        } catch (DateTimeException e) {
            throw new RecordValidationException("FIELD_VALUE_NOT_DATE", f);
        }
    }

    private String parseDateTime(String s) {
        try {
            return Instant.parse(s).toString();
        } catch (DateTimeParseException ignored) {
            // prova il formato successivo
        }
        try {
            return OffsetDateTime.parse(s).toInstant().toString();
        } catch (DateTimeParseException ignored) {
            // prova il formato successivo
        }
        try {
            return LocalDateTime.parse(s).atOffset(ZoneOffset.UTC).toInstant().toString();
        } catch (DateTimeParseException e) {
            throw new DateTimeException("data non parsabile: " + s);
        }
    }

    private Map<String, Object> coerceGeo(FieldDef f, Object v) {
        if (!(v instanceof Map<?, ?> m)) {
            throw new RecordValidationException("FIELD_VALUE_NOT_PLACE", f);
        }
        Object lat = m.get("lat");
        Object lng = m.get("lng");
        if (!(lat instanceof Number) || !(lng instanceof Number)) {
            throw new RecordValidationException("FIELD_VALUE_NOT_PLACE", f);
        }
        return Map.of("lat", ((Number) lat).doubleValue(), "lng", ((Number) lng).doubleValue());
    }
}
