package app.crm.authz;

import com.jayway.jsonpath.JsonPath;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Audit 9: le rotte che ricevono l'id di un record ma hanno il permesso di un'altra risorsa. */
class RecordRoutesTest extends AbstractAuthzTest {

    private static final Perm WORKFLOWS = new Perm("workflow", true, true, true, PermScope.ALL);
    private static final Perm CAMPAIGNS = new Perm("campaign", true, true, true, PermScope.ALL);

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, RequestPostProcessor who, String json) throws Exception {
        return mvc.perform(request.with(who).contentType(MediaType.APPLICATION_JSON).content(json)).andReturn().getResponse();
    }

    private Record contact(User owner) {
        return record("contact", owner, "firstName", "Ada", "email", UUID.randomUUID() + "@cliente.com");
    }

    @Test
    void npsInvitesReachOnlyVisibleContacts() throws Exception {
        User me = user(role(CAMPAIGNS, ro("contact", PermScope.OWN)));
        String survey = JsonPath.read(send(post("/api/nps"), as(me),
                "{\"name\":\"Prova\",\"question\":\"Ci consiglieresti?\",\"active\":true,\"cooldownDays\":30}").getContentAsString(), "$.id");
        String both = "[\"%s\",\"%s\"]".formatted(contact(me).getId(), contact(user()).getId());

        MockHttpServletResponse sent = send(post("/api/nps/{id}/invite", survey), as(me), both);
        assertEquals(200, sent.getStatus());
        assertEquals(1, JsonPath.<Integer>read(sent.getContentAsString(), "$.sent"));
        assertEquals(1, JsonPath.<Integer>read(sent.getContentAsString(), "$.skipped"));
        assertEquals(403, send(post("/api/nps/{id}/invite", survey), as(user(role(CAMPAIGNS))), both).getStatus());
    }

    @Test
    void portalInvitesNeedAReadableContact() throws Exception {
        Perm users = rw("user", PermScope.ALL);
        User me = user(role(users, ro("contact", PermScope.OWN)));
        String body = "{\"contactId\":\"%s\"}";

        assertEquals(200, send(post("/api/portal-users/invite"), as(me), body.formatted(contact(me).getId())).getStatus());
        assertEquals(404, send(post("/api/portal-users/invite"), as(me), body.formatted(contact(user()).getId())).getStatus());
        assertEquals(403, send(post("/api/portal-users/invite"), as(user(role(users))), body.formatted(contact(me).getId())).getStatus());
        // anche gli accessi del portale sono utenti: niente chiavi API
        String key = apiKey(role(users, ro("contact", PermScope.ALL)));
        assertEquals(403, send(post("/api/portal-users/invite"), withKey(key), body.formatted(contact(me).getId())).getStatus());
    }

    @Test
    void aWorkflowRunsOnlyOnAWritableRecord() throws Exception {
        User me = user(role(WORKFLOWS, rw("contact", PermScope.OWN), ro("lead", PermScope.ALL)));
        String workflow = JsonPath.read(send(post("/api/workflows"), as(me),
                "{\"name\":\"Prova\",\"trigger\":{\"type\":\"MANUAL\"},\"actions\":[]}").getContentAsString(), "$.id");
        String body = "{\"recordId\":\"%s\"}";

        assertEquals(200, send(post("/api/workflows/{id}/run", workflow), as(me), body.formatted(contact(me).getId())).getStatus());
        assertEquals(404, send(post("/api/workflows/{id}/run", workflow), as(me), body.formatted(contact(user()).getId())).getStatus());
        assertEquals(403, send(post("/api/workflows/{id}/run", workflow), as(me),
                body.formatted(record("lead", me, "name", "Sola lettura").getId())).getStatus());
    }

    @Test
    void theHistoryFollowsTheRecord() throws Exception {
        User me = user(role(ro("contact", PermScope.OWN)));
        Record theirs = contact(user());
        assertEquals(200, mvc.perform(get("/api/records/contact/{id}/history", contact(me).getId()).with(as(me))).andReturn().getResponse().getStatus());
        assertEquals(404, mvc.perform(get("/api/records/contact/{id}/history", theirs.getId()).with(as(me))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/api/records/contact/{id}/history", theirs.getId()).with(as(user(role(ro("lead", PermScope.ALL))))))
                .andReturn().getResponse().getStatus());
    }

    @Test
    void theHistoryNeverShowsHiddenFields() throws Exception {
        User sales = user(role(rw("quote", PermScope.ALL)));
        Record quote = record("quote", sales, "number", "P-" + UUID.randomUUID());
        String url = JsonPath.read(send(post("/api/quotes/{id}/accept-link", quote.getId()), as(sales), "{}").getContentAsString(), "$.url");
        String token = url.substring(url.indexOf("?t=") + 3, url.indexOf("&s="));

        String history = mvc.perform(get("/api/records/quote/{id}/history", quote.getId()).with(as(user(role(ro("quote", PermScope.ALL))))))
                .andReturn().getResponse().getContentAsString();
        assertTrue(JsonPath.<Integer>read(history, "$.items.length()") > 0, history);
        assertFalse(history.contains(token), history);
    }
}
