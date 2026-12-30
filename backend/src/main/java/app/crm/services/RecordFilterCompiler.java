package app.crm.services;

import app.crm.dtos.FilterGroup;
import app.crm.dtos.SortSpec;
import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Porting di filter-builder.ts, adattato a Postgres: l'originale filtra il JSON via
// JSON_EXTRACT/path Prisma su MySQL (coercizione di tipo automatica). Postgres ->>'campo'
// ritorna sempre text, quindi confronti su numeri/date andrebbero in ordine lessicografico se
// non castati esplicitamente: qui si risale al FieldType del FieldDef e si applica ::numeric /
// ::timestamptz / ::time / ::boolean. Stesso set di operatori e stessa whitelist SAFE_KEY
// dell'originale (anti-injection nel path JSON), query sempre con parametri JDBC (mai
// concatenazione di valori in SQL — solo il nome campo, già validato, e il cast vengono
// interpolati nel testo). Estratto da RecordQueryService per essere testabile senza DB
// (compilazione SQL pura, l'esecuzione via EntityManager resta in RecordQueryService).
@Service
public class RecordFilterCompiler {

    private static final Pattern SAFE_KEY = Pattern.compile("^[a-zA-Z0-9_]{1,64}$");

    // il testo cresce con le condizioni e con i valori di "in": un tetto solo le conta tutte. Sono circa 500 condizioni,
    // o 6000 valori
    private static final int MAX_WHERE = 20_000;
    private static final int MAX_SORTS = 5;

    // il valore che in un campo utente, o sul proprietario, vuol dire "chi sta guardando"
    private static final String ME = "$me";

    // più valori in una lista, o uno solo: si confrontano per contenimento, che vale per tutti e due
    private static final Set<FieldType> CONTAINED = Set.of(FieldType.RELATION, FieldType.LOOKUP, FieldType.USER,
            FieldType.MULTISELECT, FieldType.TAGS);

    private static final Map<String, String> COMPARISONS = Map.of(
            "eq", "=", "ne", "<>", "neq", "<>", "gt", ">", "gte", ">=", "lt", "<", "lte", "<=");

    private static final Map<String, String> NATIVE_COLUMNS = Map.of(
            "title", "title",
            "status", "status",
            "ownerId", "owner_id",
            "createdAt", "created_at",
            "updatedAt", "updated_at"
    );

    @Value("${app.timezone:Europe/Rome}")
    private String timezone = "Europe/Rome";

    // me: chi sta guardando. Un campo o un operatore che non esiste è un errore: ignorare la condizione vorrebbe dire
    // rispondere con più righe di quelle chieste, e a una campagna con più destinatari
    public String compileWhere(FilterGroup filter, ObjectType obj, UUID me, List<Object> params) {
        if (filter == null) {
            return null;
        }
        String where = compileGroup(filter, obj, me, params);
        if (where != null && where.length() > MAX_WHERE) {
            throw new BadRequestException("Il filtro ha troppe condizioni: riducilo");
        }
        return where;
    }

    public String compileOrderBy(List<SortSpec> sorts, ObjectType obj) {
        if (sorts == null || sorts.isEmpty()) {
            return "updated_at DESC";
        }
        return sorts.stream()
                .limit(MAX_SORTS)
                .map(s -> orderClause(s.getField(), "desc".equalsIgnoreCase(s.getDir()) ? "DESC" : "ASC", obj))
                .collect(Collectors.joining(", "));
    }

    // colonna nativa, oppure campo dinamico jsonb col cast del suo FieldType (stessa whitelist
    // SAFE_KEY + esistenza del FieldDef del WHERE: mai testo non validato nell'ORDER BY).
    // NULLS LAST sui dinamici: i record senza il campo (->> ritorna NULL) vanno in fondo,
    // altrimenti in DESC Postgres li metterebbe per primi. Migliora l'originale, che ordinava
    // solo le colonne native e faceva fallback silenzioso su updated_at per tutto il resto.
    private String orderClause(String field, String dir, ObjectType obj) {
        if (field == null || !SAFE_KEY.matcher(field).matches()) {
            return "updated_at " + dir;
        }
        String column = NATIVE_COLUMNS.get(field);
        if (column != null) {
            return column + " " + dir;
        }
        FieldDef fieldDef = obj != null ? findField(obj, field) : null;
        if (fieldDef == null) {
            return "updated_at " + dir;
        }
        return "(data->>'" + field + "')" + castFor(fieldDef.getType()) + " " + dir + " NULLS LAST";
    }

    @SuppressWarnings("unchecked")
    private String compileGroup(Object node, ObjectType obj, UUID me, List<Object> params) {
        String combinator = extractCombinator(node);
        List<Object> conditions = (List<Object>) extractConditions(node);
        if (conditions == null || conditions.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (Object c : conditions) {
            String compiled = isGroup(c) ? compileGroup(c, obj, me, params) : compileSingleCondition(c, obj, me, params);
            if (compiled != null && !compiled.isBlank()) {
                parts.add(compiled);
            }
        }
        if (parts.isEmpty()) {
            return null;
        }
        String joiner = "or".equalsIgnoreCase(combinator) ? " OR " : " AND ";
        return "(" + String.join(joiner, parts) + ")";
    }

    static boolean isGroup(Object node) {
        if (node instanceof FilterGroup) {
            return true;
        }
        return node instanceof Map<?, ?> m && m.containsKey("combinator");
    }

    private String extractCombinator(Object node) {
        if (node instanceof FilterGroup g) {
            return g.getCombinator();
        }
        if (node instanceof Map<?, ?> m) {
            Object c = m.get("combinator");
            return c != null ? String.valueOf(c) : null;
        }
        return null;
    }

    private Object extractConditions(Object node) {
        if (node instanceof FilterGroup g) {
            return g.getConditions();
        }
        if (node instanceof Map<?, ?> m) {
            return m.get("conditions");
        }
        return null;
    }

    private String compileSingleCondition(Object node, ObjectType obj, UUID me, List<Object> params) {
        Map<?, ?> m = node instanceof Map<?, ?> map ? map : Map.of();
        String field = String.valueOf(m.get("field"));
        if (!knows(obj, field)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILTER_FIELD_UNKNOWN", Map.of("field", field));
        }
        return compileCondition(field, String.valueOf(m.get("op")), m.get("value"), m.get("value2"), obj, me, params);
    }

    // una condizione già salvata che oggi risponderebbe con un errore: il campo non c'è più, o il valore non va bene
    boolean accepts(ObjectType obj, Map<?, ?> condition) {
        try {
            compileSingleCondition(condition, obj, null, new ArrayList<>());
            return true;
        } catch (ApiException e) {
            return false;
        }
    }

    private boolean knows(ObjectType obj, String field) {
        return SAFE_KEY.matcher(field).matches() && (NATIVE_COLUMNS.containsKey(field) || findField(obj, field) != null);
    }

    private String compileCondition(String field, String op, Object rawValue, Object value2, ObjectType obj, UUID me,
                                    List<Object> params) {
        String nativeColumn = NATIVE_COLUMNS.get(field);
        FieldType type = nativeColumn != null ? null : findField(obj, field).getType();
        String textExpr = "(data->>'" + field + "')";
        String cast = type == null ? "" : castFor(type);
        if (nativeColumn != null) {
            // un uuid e una data non si confrontano con un testo
            textExpr = "ownerId".equals(field) ? nativeColumn + "::text" : nativeColumn;
            cast = field.endsWith("At") ? "::timestamptz" : "";
        }
        Object value = "ownerId".equals(field) || type == FieldType.USER ? resolveMe(rawValue, me) : rawValue;
        Term term = new Term(field, op, textExpr + cast, cast, type != FieldType.DATE);
        if (type != null && CONTAINED.contains(type)) {
            String contained = compileContained(term, value, params);
            if (contained != null) {
                return contained;
            }
        }

        return switch (op) {
            // neq e is_empty: come li scrivono le automazioni e gli assistenti
            case "eq", "ne", "neq", "gt", "gte", "lt", "lte" -> compare(term, op, value, params);
            case "contains", "startsWith", "endsWith" -> {
                // le date del record non sono testo, quelle dentro data sì
                if (nativeColumn != null && !cast.isEmpty()) {
                    throw invalid(term);
                }
                params.add(("startsWith".equals(op) ? "" : "%") + escapeLike(text(term, value)) + ("endsWith".equals(op) ? "" : "%"));
                yield textExpr + " ILIKE ? ESCAPE '\\'";
            }
            case "between" -> {
                List<?> range = value instanceof List<?> l ? l : Arrays.asList(value, value2);
                if (range.size() != 2) {
                    throw invalid(term);
                }
                yield "(" + compare(term, "gte", range.get(0), params) + " AND " + compare(term, "lte", range.get(1), params) + ")";
            }
            case "in" -> buildInClause(term, value, params, false);
            case "nin" -> buildInClause(term, value, params, true);
            case "isEmpty", "is_empty" -> textExpr + " IS NULL";
            case "isNotEmpty" -> textExpr + " IS NOT NULL";
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "FILTER_OPERATOR_UNKNOWN",
                    Map.of("operator", op, "field", field));
        };
    }

    // il lato sinistro di un confronto. instants: il campo tiene un istante, e un giorno senza ora vale dalla mezzanotte
    // di qui a quella dopo
    private record Term(String field, String op, String expr, String cast, boolean instants) {
    }

    private String compare(Term term, String op, Object raw, List<Object> params) {
        Object value = typed(term, raw);
        String expr = term.expr();
        if (value instanceof LocalDate day) {
            OffsetDateTime start = startOf(day);
            OffsetDateTime next = startOf(day.plusDays(1));
            return switch (op) {
                case "eq" -> {
                    params.addAll(List.of(start, next));
                    yield "(" + expr + " >= ?::timestamptz AND " + expr + " < ?::timestamptz)";
                }
                case "ne", "neq" -> {
                    params.addAll(List.of(start, next));
                    yield "(" + expr + " < ?::timestamptz OR " + expr + " >= ?::timestamptz)";
                }
                default -> {
                    params.add("gt".equals(op) || "lte".equals(op) ? next : start);
                    yield expr + (op.startsWith("g") ? " >= " : " < ") + "?::timestamptz";
                }
            };
        }
        params.add(value);
        return expr + " " + COMPARISONS.get(op) + " ?" + term.cast();
    }

    private OffsetDateTime startOf(LocalDate day) {
        return day.atStartOfDay(ZoneId.of(timezone)).toInstant().atOffset(ZoneOffset.UTC);
    }

    // il valore come lo vuole il cast della colonna: uno che Postgres non sa leggere sarebbe un 500
    private Object typed(Term term, Object raw) {
        try {
            return switch (term.cast()) {
                case "::numeric" -> raw instanceof Number ? raw : number(term, raw);
                case "::boolean" -> switch (text(term, raw).toLowerCase(Locale.ROOT)) {
                    case "true", "1" -> true;
                    case "false", "0" -> false;
                    default -> throw invalid(term);
                };
                case "::time" -> LocalTime.parse(text(term, raw).strip()).toString();
                case "::timestamptz" -> moment(term, text(term, raw).strip());
                default -> text(term, raw);
            };
        } catch (DateTimeException | NumberFormatException e) {
            throw invalid(term);
        }
    }

    private static BigDecimal number(Term term, Object raw) {
        BigDecimal n = new BigDecimal(text(term, raw).strip());
        // "1e999999999" è un numero anche per Postgres, ma non ci sta
        if (Math.abs((long) n.scale()) > 1000) {
            throw invalid(term);
        }
        return n;
    }

    // un LocalDate se vale per il giorno intero, altrimenti quello da confrontare così com'è
    private Object moment(Term term, String text) {
        if ("today".equals(text) || text.length() == 10) {
            LocalDate day = "today".equals(text) ? LocalDate.now(ZoneId.of(timezone)) : LocalDate.parse(text);
            return term.instants() ? day : day.toString();
        }
        String iso = text.replace(' ', 'T');
        try {
            return OffsetDateTime.parse(iso).withOffsetSameInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            LocalDateTime.parse(iso);
            return iso;
        }
    }

    private static String text(Term term, Object raw) {
        // Postgres non tiene il carattere zero in un testo
        if (raw instanceof String s && s.indexOf('\0') < 0) {
            return s;
        }
        if (raw instanceof Number || raw instanceof Boolean) {
            return raw.toString();
        }
        throw invalid(term);
    }

    private static ApiException invalid(Term term) {
        return new ApiException(HttpStatus.BAD_REQUEST, "FILTER_VALUE_INVALID",
                Map.of("field", term.field(), "operator", term.op()));
    }

    // null per gli operatori che non confrontano il valore intero
    private String compileContained(Term term, Object value, List<Object> params) {
        String op = term.op();
        List<?> values = value instanceof List<?> l ? l : Collections.singletonList(value);
        boolean single = "eq".equals(op) || "ne".equals(op) || "neq".equals(op);
        if (!single && !"in".equals(op) && !"nin".equals(op)) {
            return null;
        }
        boolean negate = !"eq".equals(op) && !"in".equals(op);
        if (values.isEmpty()) {
            return negate ? "TRUE" : "FALSE";
        }
        String any = values.stream().map(v -> {
            params.add(text(term, v));
            return "(data->'" + term.field() + "') @> to_jsonb(?::text)";
        }).collect(Collectors.joining(" OR "));
        return negate ? "NOT (" + any + ")" : "(" + any + ")";
    }

    private static Object resolveMe(Object value, UUID me) {
        if (value instanceof List<?> list) {
            return list.stream().map(v -> resolveMe(v, me)).toList();
        }
        return ME.equals(value) && me != null ? me.toString() : value;
    }

    private String buildInClause(Term term, Object value, List<Object> params, boolean negate) {
        List<?> values = value instanceof List<?> l ? l : Collections.singletonList(value);
        if (values.isEmpty()) {
            return negate ? "TRUE" : "FALSE";
        }
        String clause;
        if (values.stream().anyMatch(v -> typed(term, v) instanceof LocalDate)) {
            clause = values.stream().map(v -> compare(term, "eq", v, params)).collect(Collectors.joining(" OR ", "(", ")"));
        } else {
            clause = term.expr() + " IN (" + values.stream().map(v -> {
                params.add(typed(term, v));
                return "?" + term.cast();
            }).collect(Collectors.joining(", ")) + ")";
        }
        return negate ? "NOT (" + clause + ")" : clause;
    }

    private String castFor(FieldType type) {
        return switch (type) {
            case NUMBER, INTEGER, BIGINT, DECIMAL, FLOAT, PERCENT, CURRENCY, RATING, DURATION, AUTONUMBER, TIMESTAMP ->
                    "::numeric";
            case DATE, DATETIME -> "::timestamptz";
            case TIME -> "::time";
            case BOOLEAN -> "::boolean";
            default -> "";
        };
    }

    private FieldDef findField(ObjectType obj, String key) {
        return obj.getFields().stream().filter(f -> f.getKey().equals(key) && !Record.PRIVATE_KEYS.contains(key)).findFirst().orElse(null);
    }

    private String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
