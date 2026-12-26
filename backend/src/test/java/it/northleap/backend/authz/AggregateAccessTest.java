package it.northleap.backend.authz;

import com.jayway.jsonpath.JsonPath;
import it.northleap.backend.entities.Chart;
import it.northleap.backend.entities.ChartType;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.Role;
import it.northleap.backend.entities.User;
import it.northleap.backend.repositories.ChartRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Audit 23 e 9: un totale non dice niente di un modulo che chi lo chiede non può leggere, né dei record altrui. */
class AggregateAccessTest extends AbstractAuthzTest {

    private static final Perm CHARTS = rw("chart", PermScope.ALL);

    @Autowired private ChartRepository charts;

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private Chart chart(String objectKey) {
        Chart chart = new Chart();
        chart.setLabel("Grafico " + UUID.randomUUID());
        chart.setType(ChartType.BAR);
        chart.setQuery(Map.of("objectKey", objectKey, "groupBy", "source", "aggregate", "count"));
        return charts.save(chart);
    }

    private ResultActions run(User user, Chart chart) throws Exception {
        return mvc.perform(get("/api/charts/{id}/run", chart.getId()).with(as(user)));
    }

    @Test
    void chartsNeedReadOnTheirModule() throws Exception {
        Chart chart = chart("lead");
        User stranger = user(role(CHARTS, ro("product", PermScope.ALL)));

        run(stranger, chart).andExpect(status().isForbidden());
        mvc.perform(get("/api/charts").with(as(stranger))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(chart.getId().toString()))));
        mvc.perform(json(post("/api/charts"), "{\"label\":\"x\",\"type\":\"BAR\",\"query\":{\"objectKey\":\"lead\"}}").with(as(stranger)))
                .andExpect(status().isForbidden());

        User reader = user(role(CHARTS, ro("lead", PermScope.ALL)));
        run(reader, chart).andExpect(status().isOk());
        mvc.perform(get("/api/charts").with(as(reader))).andExpect(jsonPath("$[*].id", hasItem(chart.getId().toString())));
        mvc.perform(json(post("/api/charts"), "{\"label\":\"x\",\"type\":\"BAR\",\"query\":{\"objectKey\":\"lead\"}}").with(as(reader)))
                .andExpect(status().isOk());
    }

    @Test
    void chartsCountOnlyOwnRecordsUnderOwnScope() throws Exception {
        String source = "s" + UUID.randomUUID();
        User me = user(role(CHARTS, rw("lead", PermScope.OWN)));
        record("lead", me, "name", "Mio", "source", source);
        record("lead", user(), "name", "Altrui", "source", source);

        run(me, chart("lead")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1))).andExpect(jsonPath("$.data[0].value").value(1));
    }

    @Test
    void reportsCountOnlyOwnRecordsUnderOwnScope() throws Exception {
        String source = "s" + UUID.randomUUID();
        Role own = role(CHARTS, rw("lead", PermScope.OWN));
        User me = user(own);
        record("lead", me, "name", "Mio", "source", source);
        record("lead", user(), "name", "Altrui", "source", source);
        String query = "{\"objectKey\":\"lead\",\"rows\":[{\"field\":\"name\",\"grain\":\"NONE\"}],\"metrics\":[{\"aggregate\":\"COUNT\"}],"
                + "\"filter\":{\"combinator\":\"and\",\"conditions\":[{\"field\":\"source\",\"op\":\"eq\",\"value\":\"" + source + "\"}]}}";

        mvc.perform(json(post("/api/reports/run"), query).with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$.dimensions", hasSize(1))).andExpect(jsonPath("$.dimensions[0][0]").value("Mio"));
        mvc.perform(json(post("/api/reports/run"), query).with(as(user(role(CHARTS, ro("lead", PermScope.ALL))))))
                .andExpect(jsonPath("$.dimensions", hasSize(2)));
    }

    @Test
    void aSavedReportCannotReadAnotherModuleThanTheOneItDeclares() throws Exception {
        record("lead", user(), "name", "Segreto");
        User me = user(role(CHARTS, ro("product", PermScope.ALL)));
        // dichiara "product", che può leggere, ma la query punta a "lead"
        String body = "{\"title\":\"x\",\"render\":\"GRID\",\"objectKey\":\"product\",\"personal\":true,\"query\":"
                + "{\"objectKey\":\"lead\",\"rows\":[{\"field\":\"name\"}],\"metrics\":[{\"aggregate\":\"COUNT\"}]}}";

        var created = mvc.perform(json(post("/api/reports"), body).with(as(me))).andReturn().getResponse();
        if (created.getStatus() == 200) {
            String id = JsonPath.read(created.getContentAsString(), "$.id");
            mvc.perform(post("/api/reports/{id}/run", id).with(as(me))).andExpect(status().isForbidden());
        } else {
            assertEquals(403, created.getStatus());
        }
    }
}
