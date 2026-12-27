package app.crm.authz;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Un contatto con un'azienda e il tipo proposto diventa aziendale; e gli errori di un campo arrivano nella lingua di chi chiede. */
class ContactTypeTest extends AbstractAuthzTest {

    private static MockHttpServletRequestBuilder data(MockHttpServletRequestBuilder request, String data) {
        return request.contentType(MediaType.APPLICATION_JSON).content("{\"data\":{" + data + "}}");
    }

    private String type(String id) {
        return String.valueOf(records.findById(UUID.fromString(id)).orElseThrow().getData().get("type"));
    }

    @Test
    void aContactOfACompanyIsNotPrivate() throws Exception {
        User me = user(role(rw("contact", PermScope.ALL), rw("company", PermScope.ALL)));
        Record company = record("company", me, "name", "Officina");
        String linked = "\"company\":\"" + company.getId() + "\"";

        String id = JsonPath.read(mvc.perform(data(post("/api/records/contact"), "\"firstName\":\"Ada\"").with(as(me)))
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(), "$.id");
        assertEquals("private", type(id));
        mvc.perform(data(patch("/api/records/contact/" + id), linked).with(as(me))).andExpect(status().isOk());
        assertEquals("company", type(id));

        // rimesso a mano resta com'è, anche salvando altro
        mvc.perform(data(patch("/api/records/contact/" + id), "\"type\":\"private\"").with(as(me))).andExpect(status().isOk());
        mvc.perform(data(patch("/api/records/contact/" + id), "\"role\":\"Titolare\"").with(as(me))).andExpect(status().isOk());
        assertEquals("private", type(id));

        String born = JsonPath.read(mvc.perform(data(post("/api/records/contact"), "\"firstName\":\"Ada\"," + linked).with(as(me)))
                .andReturn().getResponse().getContentAsString(), "$.id");
        assertEquals("company", type(born));
    }

    @Test
    void aRefusedValueIsExplainedInTheLanguageOfTheRequest() throws Exception {
        User me = user(role(rw("contact", PermScope.ALL)));
        mvc.perform(data(post("/api/records/contact"), "\"firstName\":\"Ada\",\"email\":\"ada\"").header("Accept-Language", "en").with(as(me)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FIELD_VALUE_NOT_EMAIL"))
                .andExpect(jsonPath("$.params.key").value("email"))
                .andExpect(jsonPath("$.message").value("Email: not a valid email address."));
    }
}
