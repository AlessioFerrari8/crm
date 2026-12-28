package app.crm.services;

import app.crm.dtos.FilterGroup;
import app.crm.dtos.SortSpec;
import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecordFilterCompilerTest {

    private static final UUID ME = UUID.randomUUID();

    private RecordFilterCompiler compiler;
    private ObjectType obj;

    @BeforeEach
    void setUp() {
        compiler = new RecordFilterCompiler();
        obj = new ObjectType();
        obj.setFields(List.of(
                field("amount", FieldType.NUMBER),
                field("dueDate", FieldType.DATE),
                field("active", FieldType.BOOLEAN),
                field("name", FieldType.TEXT),
                field("assignee", FieldType.USER)
        ));
    }

    private FieldDef field(String key, FieldType type) {
        FieldDef f = new FieldDef();
        f.setKey(key);
        f.setType(type);
        return f;
    }

    private Map<String, Object> cond(String field, String op, Object value) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("field", field);
        m.put("op", op);
        m.put("value", value);
        return m;
    }

    private Map<String, Object> condBetween(String field, Object value, Object value2) {
        Map<String, Object> m = cond(field, "between", value);
        m.put("value2", value2);
        return m;
    }

    private FilterGroup group(String combinator, Object... conditions) {
        FilterGroup g = new FilterGroup();
        g.setCombinator(combinator);
        g.setConditions(new ArrayList<>(List.of(conditions)));
        return g;
    }

    // ogni condizione e ogni valore di "in" è un confronto in più su ogni record del modulo
    @Test
    void hugeFiltersAreRejected() {
        Object[] conditions = java.util.stream.IntStream.range(0, 2_000).mapToObj(i -> cond("name", "contains", "x" + i)).toArray();
        List<Integer> values = java.util.stream.IntStream.range(0, 50_000).boxed().toList();

        assertThrows(BadRequestException.class, () -> compiler.compileWhere(group("or", conditions), obj, ME, new ArrayList<>()));
        assertThrows(BadRequestException.class, () -> compiler.compileWhere(group("and", cond("amount", "in", values)), obj, ME, new ArrayList<>()));
        // una selezione grande ma sensata passa
        assertTrue(compiler.compileWhere(group("and", cond("amount", "in", values.subList(0, 500))), obj, ME, new ArrayList<>()).contains(" IN ("));
    }

    @Test
    void eqOnDynamicNumericFieldAppliesNumericCast() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", cond("amount", "eq", 500)), obj, ME, params);

        assertTrue(sql.contains("(data->>'amount')::numeric = ?::numeric"));
        assertEquals(List.of(500), params);
    }

    @Test
    void dateFieldUsesTimestamptzCast() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", cond("dueDate", "gt", "2026-01-01")), obj, ME, params);

        assertTrue(sql.contains("::timestamptz"));
    }

    @Test
    void booleanFieldUsesBooleanCast() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", cond("active", "eq", true)), obj, ME, params);

        assertTrue(sql.contains("::boolean"));
    }

    @Test
    void textFieldHasNoCast() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", cond("name", "eq", "Acme")), obj, ME, params);

        assertTrue(sql.contains("(data->>'name') = ?"));
        assertFalse(sql.contains("(data->>'name')::"));
    }

    @Test
    void nativeColumnConditionUsesColumnDirectlyNoCast() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", cond("ownerId", "eq", "user-1")), obj, ME, params);

        assertTrue(sql.contains("owner_id::text = ?"));
        assertFalse(sql.contains("data->>"));
    }

    @Test
    void allComparisonOperatorsProduceExpectedSql() {
        record Case(String op, String expectedFragment) {
        }
        List<Case> cases = List.of(
                new Case("ne", "<> ?"),
                new Case("gt", "> ?"),
                new Case("gte", ">= ?"),
                new Case("lt", "< ?"),
                new Case("lte", "<= ?")
        );
        for (Case c : cases) {
            List<Object> params = new ArrayList<>();
            String sql = compiler.compileWhere(group("and", cond("amount", c.op(), 10)), obj, ME, params);
            assertTrue(sql.contains(c.expectedFragment()), "operator " + c.op() + " -> " + sql);
            assertEquals(List.of(10), params);
        }
    }

    @Test
    void betweenBindsBothValuesAndsTwoComparisons() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", condBetween("amount", 10, 100)), obj, ME, params);

        assertTrue(sql.contains(">= ?::numeric"));
        assertTrue(sql.contains("<= ?::numeric"));
        assertTrue(sql.contains(" AND "));
        assertEquals(List.of(10, 100), params);
    }

    @Test
    void inBindsEachValueAsPlaceholder() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", cond("amount", "in", List.of(1, 2, 3))), obj, ME, params);

        assertTrue(sql.contains("IN (?::numeric, ?::numeric, ?::numeric)"));
        assertEquals(List.of(1, 2, 3), params);
    }

    @Test
    void ninWrapsInNot() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", cond("amount", "nin", List.of(1, 2))), obj, ME, params);

        assertTrue(sql.contains("NOT ("));
        assertTrue(sql.contains("IN (?::numeric, ?::numeric)"));
    }

    @Test
    void containsStartsWithEndsWithUseEscapedIlike() {
        List<Object> params1 = new ArrayList<>();
        String containsSql = compiler.compileWhere(group("and", cond("name", "contains", "100%_off")), obj, ME, params1);
        assertTrue(containsSql.contains("ILIKE ? ESCAPE '\\'"));
        assertEquals("%100\\%\\_off%", params1.get(0));

        List<Object> params2 = new ArrayList<>();
        String startsSql = compiler.compileWhere(group("and", cond("name", "startsWith", "Acme")), obj, ME, params2);
        assertEquals("Acme%", params2.get(0));
        assertTrue(startsSql.contains("ILIKE"));

        List<Object> params3 = new ArrayList<>();
        String endsSql = compiler.compileWhere(group("and", cond("name", "endsWith", "Corp")), obj, ME, params3);
        assertEquals("%Corp", params3.get(0));
    }

    @Test
    void isEmptyAndIsNotEmptyAddNoParams() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(group("and", cond("name", "isEmpty", null)), obj, ME, params);
        assertTrue(sql.contains("IS NULL"));
        assertTrue(params.isEmpty());

        List<Object> params2 = new ArrayList<>();
        String sql2 = compiler.compileWhere(group("and", cond("name", "isNotEmpty", null)), obj, ME, params2);
        assertTrue(sql2.contains("IS NOT NULL"));
        assertTrue(params2.isEmpty());
    }

    @Test
    void nestedGroupsCombineWithCorrectJoinerAndParens() {
        Map<String, Object> nestedAnd = Map.of(
                "combinator", "and",
                "conditions", List.of(cond("amount", "gt", 100), cond("active", "eq", true))
        );
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(
                group("or", cond("name", "eq", "Acme"), nestedAnd), obj, ME, params);

        assertTrue(sql.contains(" OR "));
        assertTrue(sql.contains(" AND "));
        // il gruppo annidato deve essere tra parentesi
        assertTrue(sql.matches(".*\\(\\(data->>'amount'\\)::numeric > \\?::numeric AND \\(data->>'active'\\)::boolean = \\?::boolean\\).*"));
        assertEquals(List.of("Acme", 100, true), params);
    }

    // ignorarla allargherebbe la lista senza dirlo
    @Test
    void unknownFieldsAreRefusedByName() {
        for (String field : List.of("doesNotExist", "amount field", "amount'; DROP TABLE record;--")) {
            ApiException e = assertThrows(ApiException.class, () -> compiler.compileWhere(
                    group("and", group("or", cond(field, "eq", 1))), obj, ME, new ArrayList<>()));
            assertEquals("FILTER_FIELD_UNKNOWN", e.getCode());
            assertEquals(Map.of("field", field), e.getParams());
        }
    }

    @Test
    void unknownOperatorsAreRefused() {
        for (String field : List.of("name", "assignee", "status")) {
            ApiException e = assertThrows(ApiException.class, () -> compiler.compileWhere(
                    group("and", cond(field, "like", "x")), obj, ME, new ArrayList<>()));
            assertEquals("FILTER_OPERATOR_UNKNOWN", e.getCode());
            assertEquals(Map.of("field", field, "operator", "like"), e.getParams());
        }
    }

    @Test
    void theOperatorsOfWorkflowsAreAccepted() {
        assertEquals(compiler.compileWhere(group("and", cond("amount", "ne", 1), cond("name", "isEmpty", null)), obj, ME, new ArrayList<>()),
                compiler.compileWhere(group("and", cond("amount", "neq", 1), cond("name", "is_empty", null)), obj, ME, new ArrayList<>()));
    }

    @Test
    void meIsWhoIsLooking() {
        List<Object> params = new ArrayList<>();
        compiler.compileWhere(group("or", cond("assignee", "eq", "$me"), cond("ownerId", "in", List.of("$me", "x")),
                cond("name", "eq", "$me")), obj, ME, params);

        assertEquals(List.of(ME.toString(), ME.toString(), "x", "$me"), params);
    }

    @Test
    void nullFilterCompilesToNoClause() {
        List<Object> params = new ArrayList<>();
        String sql = compiler.compileWhere(null, obj, ME, params);

        assertNull(sql);
    }

    @Test
    void orderByNativeFieldUsesColumnAndDirection() {
        SortSpec s = new SortSpec();
        s.setField("title");
        s.setDir("asc");

        String sql = compiler.compileOrderBy(List.of(s), obj);

        assertEquals("title ASC", sql);
    }

    @Test
    void orderByDynamicNumericFieldUsesJsonExprWithCastAndNullsLast() {
        SortSpec s = new SortSpec();
        s.setField("amount");
        s.setDir("desc");

        String sql = compiler.compileOrderBy(List.of(s), obj);

        assertEquals("(data->>'amount')::numeric DESC NULLS LAST", sql);
    }

    @Test
    void orderByDynamicTextFieldHasNoCast() {
        SortSpec s = new SortSpec();
        s.setField("name");
        s.setDir("asc");

        String sql = compiler.compileOrderBy(List.of(s), obj);

        assertEquals("(data->>'name') ASC NULLS LAST", sql);
    }

    @Test
    void orderByUnknownFieldFallsBackToUpdatedAt() {
        SortSpec s = new SortSpec();
        s.setField("nonEsiste");
        s.setDir("desc");

        String sql = compiler.compileOrderBy(List.of(s), obj);

        assertEquals("updated_at DESC", sql);
    }

    @Test
    void orderByInjectionAttemptFallsBackToUpdatedAt() {
        SortSpec s = new SortSpec();
        s.setField("amount; DROP TABLE record--");
        s.setDir("asc");

        String sql = compiler.compileOrderBy(List.of(s), obj);

        assertEquals("updated_at ASC", sql);
    }

    @Test
    void orderByEmptyListFallsBackToUpdatedAtDesc() {
        String sql = compiler.compileOrderBy(List.of(), obj);
        assertEquals("updated_at DESC", sql);

        String sqlNull = compiler.compileOrderBy(null, obj);
        assertEquals("updated_at DESC", sqlNull);
    }
}
