package app.crm.timeline;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Telefonate, riunioni e WhatsApp si spengono come gli altri moduli: niente di nuovo, e quello che c'è resta
class ChannelModulesTest extends TimelineTestBase {

    private static final List<String> CHANNELS = List.of("channel_phone", "channel_meetings", "channel_whatsapp");

    private User admin;

    @BeforeEach
    void anAdministrator() {
        admin = user(systemRole("admin"));
    }

    @AfterEach
    void everythingOnAgain() throws Exception {
        for (String key : CHANNELS) turn(key, true);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, User who, String body) throws Exception {
        return mvc.perform(request.with(as(who)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions turn(String key, boolean enabled) throws Exception {
        return send(put("/api/modules/" + key), admin, "{\"enabled\":" + enabled + "}").andExpect(status().isOk());
    }

    private ResultActions write(User who, String what, Record about) throws Exception {
        return send(post("/api/activities"), who, "{" + what + ",\"recordIds\":[\"" + about.getId() + "\"]}");
    }

    @Test
    void aChannelThatIsOffTakesNothingNewAndKeepsWhatItHas() throws Exception {
        User anna = user(everything(PermScope.OWN));
        Record rossi = company(anna, "Rossi");
        Map<String, String> written = Map.of("channel_phone", "\"kind\":\"call\"", "channel_meetings", "\"kind\":\"meeting\"",
                "channel_whatsapp", "\"kind\":\"chat\",\"channel\":\"whatsapp\"");
        Map<String, String> names = Map.of("channel_phone", "Telefonate", "channel_meetings", "Riunioni", "channel_whatsapp", "WhatsApp");
        for (String key : CHANNELS) {
            String old = JsonPath.read(write(anna, written.get(key), rossi).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");
            turn(key, false);
            mvc.perform(get("/api/auth/me").with(as(anna))).andExpect(jsonPath("$.disabledModules", hasItem(key)));

            for (String other : CHANNELS) {
                ResultActions answer = write(anna, written.get(other), rossi);
                if (!other.equals(key)) answer.andExpect(status().isOk());
                else answer.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MODULE_OFF"))
                        .andExpect(jsonPath("$.params.module").value(names.get(key)));
            }
            write(anna, "\"kind\":\"chat\",\"channel\":\"sms\"", rossi).andExpect(status().isOk());
            mvc.perform(get("/api/records/{id}/timeline", rossi.getId()).with(as(anna))).andExpect(jsonPath("$.items[*].id", hasItem(old)));
            send(patch("/api/activities/" + old), anna, "{\"body\":\"corretta\"}").andExpect(status().isOk());
            mvc.perform(delete("/api/activities/" + old).with(as(anna))).andExpect(status().is2xxSuccessful());

            turn(key, true);
            write(anna, written.get(key), rossi).andExpect(status().isOk());
        }
    }

    @Test
    void theListSaysHowMuchEachChannelKeeps() throws Exception {
        User anna = user(everything(PermScope.OWN));
        Record rossi = company(anna, "Rossi");
        Map<String, Long> before = kept();
        write(anna, "\"kind\":\"call\"", rossi);
        write(anna, "\"kind\":\"call\"", rossi);
        write(anna, "\"kind\":\"chat\",\"channel\":\"whatsapp\"", rossi);
        write(anna, "\"kind\":\"chat\",\"channel\":\"sms\"", rossi);
        Map<String, Long> after = kept();
        assertEquals(List.of(2L, 0L, 1L), CHANNELS.stream().map(key -> after.get(key) - before.get(key)).toList());
    }

    private Map<String, Long> kept() throws Exception {
        String list = mvc.perform(get("/api/modules").with(as(admin))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return CHANNELS.stream().collect(Collectors.toMap(key -> key,
                key -> JsonPath.<List<Number>>read(list, "$[?(@.key == '" + key + "')].records").getFirst().longValue()));
    }

    @Test
    void onlyAnAdministratorSwitchesAChannel() throws Exception {
        send(put("/api/modules/channel_phone"), user(systemRole("member")), "{\"enabled\":false}").andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/me").with(as(admin))).andExpect(jsonPath("$.disabledModules", not(hasItem("channel_phone"))));
    }
}
