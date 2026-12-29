package app.crm.authz;

import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.repositories.FieldDefRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** I filtri delle liste contro Postgres: relazioni multiple, "io", campi e confronti che non esistono, viste salvate. */
class RecordFilterTest extends AbstractAuthzTest {

    @Autowired private FieldDefRepository fields;

    private String type;
    private User me;
    private FieldDef company;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void ownType() {
        ObjectType object = new ObjectType();
        object.setKey("f" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        object.setLabel("Filtri");
        object.setPluralLabel("Filtri");
        object = objectTypes.save(object);
        type = object.getKey();
        field(object, "people", FieldType.RELATION, Map.of("multiple", true));
        company = field(object, "company", FieldType.RELATION, Map.of());
        field(object, "agent", FieldType.USER, Map.of());
        field(object, "day", FieldType.DATE, Map.of());
        field(object, "moment", FieldType.DATETIME, Map.of());
        field(object, "hour", FieldType.TIME, Map.of());
        field(object, "amount", FieldType.NUMBER, Map.of());
        field(object, "active", FieldType.BOOLEAN, Map.of());
        field(object, "note", FieldType.TEXT, Map.of());
        me = user(role(rw(type, PermScope.ALL)));
    }

    private FieldDef field(ObjectType object, String key, FieldType kind, Map<String, Object> config) {
        FieldDef f = new FieldDef();
        f.setObjectType(object);
        f.setKey(key);
        f.setLabel(key);
        f.setType(kind);
        f.setConfig(config);
        return fields.save(f);
    }

    private ResultActions query(String... conditions) throws Exception {
        return mvc.perform(post("/api/records/" + type + "/query").contentType(MediaType.APPLICATION_JSON).header("Accept-Language", "it")
                .content("{\"filter\":{\"combinator\":\"and\",\"conditions\":[" + String.join(",", conditions) + "]}}").with(as(me)));
    }

    private static String condition(String field, String op, String value) {
        return "{\"field\":\"%s\",\"op\":\"%s\",\"value\":%s}".formatted(field, op, value);
    }

    private void finds(ResultActions result, Record... expected) throws Exception {
        result.andExpect(status().isOk()).andExpect(jsonPath("$.items[*].id",
                containsInAnyOrder(List.of(expected).stream().map(r -> (Object) r.getId().toString()).toArray())));
    }

    @Test
    void aMultipleRelationMatchesEachOfItsRecords() throws Exception {
        String anna = UUID.randomUUID().toString(), bruno = UUID.randomUUID().toString(), carla = UUID.randomUUID().toString();
        Record both = record(type, me, "people", List.of(anna, bruno), "company", anna);
        Record one = record(type, me, "people", List.of(bruno), "company", bruno);
        record(type, me);

        finds(query(condition("people", "eq", "\"" + anna + "\"")), both);
        finds(query(condition("people", "eq", "\"" + bruno + "\"")), both, one);
        finds(query(condition("people", "ne", "\"" + anna + "\"")), one);
        finds(query(condition("people", "in", "[\"" + anna + "\",\"" + carla + "\"]")), both);
        finds(query(condition("people", "nin", "[\"" + anna + "\",\"" + carla + "\"]")), one);
        finds(query(condition("company", "eq", "\"" + bruno + "\"")), one);
    }

    @Test
    void meOnUserFieldsAndOwner() throws Exception {
        User other = user();
        Record mine = record(type, me, "agent", other.getId().toString());
        Record forMe = record(type, other, "agent", me.getId().toString());

        finds(query(condition("agent", "eq", "\"$me\"")), forMe);
        finds(query(condition("ownerId", "eq", "\"$me\"")), mine);
        finds(query(condition("createdAt", "gt", "\"2020-01-01T00:00:00Z\"")), mine, forMe);
    }

    @Test
    void anUnknownFieldOrOperatorIsAnErrorThatNamesIt() throws Exception {
        record(type, me);
        query(condition("deleted_field", "eq", "1")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILTER_FIELD_UNKNOWN")).andExpect(jsonPath("$.params.field").value("deleted_field"));
        query(condition("title", "like", "1")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILTER_OPERATOR_UNKNOWN")).andExpect(jsonPath("$.params.operator").value("like"));
        query("{\"op\":\"eq\"}").andExpect(status().isBadRequest());
    }

    // il 10 marzo di qui va dalle 23:00Z del 9 alle 23:00Z del 10
    @Test
    void aDayIsAWholeDayHere() throws Exception {
        Record before = record(type, me, "moment", "2026-03-09T22:59:59Z", "day", "2026-03-09");
        Record first = record(type, me, "moment", "2026-03-09T23:00:00Z", "day", "2026-03-10");
        Record last = record(type, me, "moment", "2026-03-10T22:59:59Z", "day", "2026-03-10");
        Record after = record(type, me, "moment", "2026-03-10T23:00:00Z", "day", "2026-03-11");
        for (Record r : List.of(before, first, last, after)) {
            jdbc.update("UPDATE record SET created_at = (data->>'moment')::timestamptz WHERE id = ?", r.getId());
        }

        String day = "\"2026-03-10\"";
        for (String field : List.of("createdAt", "moment", "day")) {
            finds(query(condition(field, "eq", day)), first, last);
            finds(query(condition(field, "ne", day)), before, after);
            finds(query(condition(field, "lt", day)), before);
            finds(query(condition(field, "lte", day)), before, first, last);
            finds(query(condition(field, "gt", day)), after);
            finds(query(condition(field, "gte", day)), first, last, after);
            finds(query(condition(field, "between", "[" + day + "," + day + "]")), first, last);
            finds(query(condition(field, "in", "[" + day + ",\"2026-03-09\"]")), before, first, last);
            finds(query(condition(field, "nin", "[" + day + "]")), before, after);
        }
        // con l'ora il confronto è esatto
        finds(query(condition("createdAt", "eq", "\"2026-03-10T00:00:00+01:00\"")), first);
        finds(query(condition("moment", "gt", "\"2026-03-10T22:59:59Z\"")), after);
    }

    @Test
    void whatWasCreatedTodayIsFoundToday() throws Exception {
        Record now = record(type, me);
        String today = "\"" + LocalDate.now(ZoneId.of("Europe/Rome")) + "\"";
        for (String op : List.of("eq", "lte", "gte")) finds(query(condition("createdAt", op, today)), now);
        finds(query(condition("createdAt", "eq", "\"today\"")), now);
    }

    @Test
    void aValueThatDoesNotSuitTheFieldIsAnErrorInWords() throws Exception {
        record(type, me, "amount", 5, "hour", "14:30", "active", true);
        List<String> wrong = List.of(condition("amount", "between", "[1]"), condition("amount", "between", "[1,2,3]"),
                condition("amount", "between", "1"), condition("amount", "eq", "\"\""), condition("amount", "gt", "\"tanto\""),
                condition("amount", "eq", "\"1e999999999\""), condition("amount", "in", "[1,null]"), condition("amount", "in", "null"),
                condition("amount", "eq", "[5]"), condition("createdAt", "eq", "\"\""), condition("createdAt", "contains", "\"2026\""),
                condition("createdAt", "lt", "\"2026-02-30\""), condition("day", "eq", "5"), condition("moment", "gt", "null"),
                condition("hour", "eq", "\"25:00\""), condition("active", "eq", "\"forse\""), condition("title", "eq", "null"),
                condition("title", "contains", "{\"a\":1}"), condition("title", "eq", "\"a\\u0000\""), condition("agent", "eq", "null"));
        for (String condition : wrong) {
            query(condition).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILTER_VALUE_INVALID"))
                    .andExpect(jsonPath("$.message").value("Nel filtro manca un valore, o quello scritto non va bene per il campo scelto."));
        }
    }

    @Test
    void valuesWrittenInAnotherWayStillMatch() throws Exception {
        Record r = record(type, me, "amount", 5, "hour", "14:30", "active", true, "note", "12", "day", "2026-03-10");
        for (String condition : List.of(condition("amount", "between", "[1,5]"), condition("amount", "eq", "\"5\""),
                condition("hour", "gt", "\"09:00\""), condition("active", "eq", "\"true\""), condition("active", "eq", "1"),
                condition("note", "eq", "12"), condition("moment", "isEmpty", "null"),
                condition("createdAt", "between", "[\"0001-01-01\",\"9999-12-31\"]"),
                condition("day", "between", "[\"0001-01-01\",\"9999-12-31\"]"))) {
            finds(query(condition), r);
        }
        mvc.perform(post("/api/records/" + type + "/query").contentType(MediaType.APPLICATION_JSON).with(as(me))
                .content("{\"sort\":[{\"field\":\"hour\",\"dir\":\"asc\"}]}")).andExpect(status().isOk());
    }

    @Test
    void aSavedViewWithAValueThatDoesNotSuitStillOpens() throws Exception {
        String view = "{\"objectKey\":\"" + type + "\",\"name\":\"Vista\",\"config\":{\"filter\":{\"combinator\":\"and\",\"conditions\":["
                + condition("amount", "gt", "\"tanto\"") + "," + condition("agent", "eq", "\"$me\"") + "]}}}";
        mvc.perform(post("/api/views").contentType(MediaType.APPLICATION_JSON).content(view).with(as(me))).andExpect(status().isOk());

        mvc.perform(get("/api/views").param("objectKey", type).with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].removedFields", contains("amount")))
                .andExpect(jsonPath("$[0].config.filter.conditions[*].field", contains("agent")));
    }

    @Test
    void aSavedViewOutlivesTheFieldsItNames() throws Exception {
        String view = "{\"objectKey\":\"" + type + "\",\"name\":\"Vista\",\"config\":{\"q\":\"x\",\"filter\":{\"combinator\":\"and\",\"conditions\":["
                + condition("agent", "eq", "\"$me\"") + ",{\"combinator\":\"or\",\"conditions\":[" + condition("title", "contains", "\"a\"")
                + "," + condition("company", "eq", "\"b\"") + "]}]}}}";
        mvc.perform(post("/api/views").contentType(MediaType.APPLICATION_JSON).content(view).with(as(me)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.removedFields", hasSize(0)));
        fields.delete(company);

        mvc.perform(get("/api/views").param("objectKey", type).with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].removedFields[0]").value("company"))
                .andExpect(jsonPath("$[0].config.q").value("x"))
                .andExpect(jsonPath("$[0].config.filter.conditions", hasSize(2)))
                .andExpect(jsonPath("$[0].config.filter.conditions[1].conditions", hasSize(1)));
    }
}
