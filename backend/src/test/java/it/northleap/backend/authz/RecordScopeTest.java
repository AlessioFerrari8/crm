package it.northleap.backend.authz;

import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.Role;
import it.northleap.backend.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Audit 9: chi ha scope OWN non apre per id il record di un altro, da nessuna strada. */
class RecordScopeTest extends AbstractAuthzTest {

    @Test
    void ownScopeCannotOpenSomeoneElsesRecordById() throws Exception {
        Role own = role(rw("lead", PermScope.OWN));
        User me = user(own);
        User other = user(own);
        Record theirs = record("lead", other, "name", "Lead altrui");
        Record mine = record("lead", me, "name", "Lead mio");

        // 404 e non 403: con scope OWN i record degli altri non esistono
        mvc.perform(get("/api/records/lead/{id}", theirs.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(get("/api/records/lead/{id}", mine.getId()).with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$.record.id").value(mine.getId().toString()));
    }

    @Test
    void ownScopeCannotReadHistoryOrPdfOfSomeoneElsesRecord() throws Exception {
        Role own = role(rw("quote", PermScope.OWN), ro("page", PermScope.ALL));
        User me = user(own);
        Record theirs = record("quote", user(own), "number", "2026-1");

        mvc.perform(get("/api/records/quote/{id}/history", theirs.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(get("/api/pdf/{id}", theirs.getId()).with(as(me))).andExpect(status().isNotFound());
    }

    @Test
    void allScopeStillOpensEveryRecord() throws Exception {
        Record theirs = record("lead", user(), "name", "Lead altrui");

        mvc.perform(get("/api/records/lead/{id}", theirs.getId()).with(as(user(role(ro("lead", PermScope.ALL))))))
                .andExpect(status().isOk());
        // TEAM vale come ALL, scelta documentata
        mvc.perform(get("/api/records/lead/{id}", theirs.getId()).with(as(user(role(ro("lead", PermScope.TEAM))))))
                .andExpect(status().isOk());
    }

    @Test
    void ownScopeAppliesToApiKeysToo() throws Exception {
        String key = apiKey(role(rw("lead", PermScope.OWN)));
        Record theirs = record("lead", user(), "name", "Lead di un utente");
        String body = "{\"ids\":[\"" + theirs.getId() + "\"],\"action\":\"UPDATE\",\"set\":{\"name\":\"rubato\"}}";

        mvc.perform(get("/api/records/lead").with(withKey(key))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/records/lead/{id}", theirs.getId()).with(withKey(key))).andExpect(status().isNotFound());
        mvc.perform(post("/api/records/lead/bulk").with(withKey(key)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.affected").value(0));
        org.junit.jupiter.api.Assertions.assertEquals("Lead di un utente", reload(theirs).getData().get("name"));
    }

    @Test
    void ownScopeApiKeyCannotAssignRecordsToAnyone() throws Exception {
        String key = apiKey(role(rw("lead", PermScope.OWN)));
        User victim = user();

        String id = com.jayway.jsonpath.JsonPath.read(mvc.perform(post("/api/records/lead").with(withKey(key))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"data\":{\"name\":\"Da chiave\"},\"ownerId\":\"" + victim.getId() + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");

        org.junit.jupiter.api.Assertions.assertNull(records.findById(java.util.UUID.fromString(id)).orElseThrow().getOwnerId());
    }
}
