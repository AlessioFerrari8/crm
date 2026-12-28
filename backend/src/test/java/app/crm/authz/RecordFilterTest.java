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
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.UUID;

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
