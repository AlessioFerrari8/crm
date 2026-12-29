package app.crm.timeline;

import app.crm.authz.AbstractAuthzTest;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.Role;
import app.crm.entities.User;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ActivityTest extends AbstractAuthzTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService service;
    @Autowired private TransactionTemplate tx;

    private Role sales(PermScope scope) {
        return role(rw("activity", scope), rw("company", scope), rw("contact", scope), rw("task", scope), rw("calendar_event", scope));
    }

    private ResultActions send(RequestPostProcessor who, String json) throws Exception {
        return mvc.perform(post("/api/activities").with(who).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String call(Record about) {
        return "{\"kind\":\"call\",\"direction\":\"out\",\"outcome\":\"answered\",\"body\":\"Vuole il preventivo\",\"recordIds\":[\"" + about.getId() + "\"]}";
    }

    private String logged(User who, Record about) throws Exception {
        return JsonPath.read(send(as(who), call(about)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    @Test
    void aCallIsLoggedWithTheTaskThatFollows() throws Exception {
        User anna = user(sales(PermScope.OWN));
        Record company = record("company", user(), "name", "Rossi");
        Record contact = record("contact", anna, "firstName", "Mario", "company", company.getId().toString());

        String body = send(as(anna), """
                {"kind":"call","outcome":"call_back","durationMin":3,"recordIds":["%s"],
                 "nextTask":{"title":"Richiamare","dueDate":"2031-01-02T09:00:00Z"}}""".formatted(contact.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channel").value("phone"))
                .andExpect(jsonPath("$.status").value("done"))
                .andExpect(jsonPath("$.source").value("manual"))
                .andExpect(jsonPath("$.author").value("Utente di prova"))
                .andExpect(jsonPath("$.canEdit").value(true))
                .andExpect(jsonPath("$.records[0].role").value("main"))
                .andReturn().getResponse().getContentAsString();

        Record task = records.findById(UUID.fromString(JsonPath.read(body, "$.nextTaskId"))).orElseThrow();
        assertEquals(contact.getId().toString(), task.getData().get("contact"));
        assertEquals(anna.getId().toString(), task.getData().get("assignee"));
        // l'azienda non è sua: non la può collegare, e non per questo si perde la chiamata
        assertEquals(null, task.getData().get("company"));
    }

    @Test
    void withoutTheRightToCreateTasksNothingIsSaved() throws Exception {
        User anna = user(role(rw("activity", PermScope.ALL), ro("contact", PermScope.ALL)));
        Record contact = record("contact", null, "firstName", "Mario");
        send(as(anna), """
                {"kind":"call","recordIds":["%s"],"nextTask":{"title":"Richiamare"}}""".formatted(contact.getId()))
                .andExpect(status().isForbidden());
        assertEquals(0, jdbc.queryForObject("select count(*) from activity_link where record_id = ?", Integer.class, contact.getId()));
    }

    @Test
    void itIsReadThroughTheRecordsItIsAbout() throws Exception {
        User anna = user(sales(PermScope.OWN));
        User bruno = user(sales(PermScope.OWN));
        Record hers = record("contact", anna, "firstName", "Mario");
        Record his = record("contact", bruno, "firstName", "Lucia");
        String id = logged(anna, hers);

        mvc.perform(get("/api/activities/{id}", id).with(as(anna))).andExpect(status().isOk());
        mvc.perform(get("/api/activities/{id}", id).with(as(bruno))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACTIVITY_NOT_FOUND"));
        // il record si legge, le attività no
        mvc.perform(get("/api/activities/{id}", id).with(as(user(role(ro("contact", PermScope.ALL)))))).andExpect(status().isNotFound());

        tx.executeWithoutResult(s -> service.addLinks(hers.getId(), List.of(his.getId())));
        tx.executeWithoutResult(s -> service.addLinks(hers.getId(), List.of(his.getId())));
        // la vede perché parla anche di un suo contatto, ma l'altro contatto non lo vede
        mvc.perform(get("/api/activities/{id}", id).with(as(bruno))).andExpect(status().isOk())
                .andExpect(jsonPath("$.records", hasSize(1)))
                .andExpect(jsonPath("$.records[0].id").value(his.getId().toString()))
                .andExpect(jsonPath("$.canEdit").value(false));

        his.setDeleted(true);
        records.save(his);
        mvc.perform(get("/api/activities/{id}", id).with(as(bruno))).andExpect(status().isNotFound());
    }

    @Test
    void writingNeedsThePermissionAndRecordsThatCanBeRead() throws Exception {
        User anna = user(sales(PermScope.OWN));
        Record others = record("contact", user(), "firstName", "Mario");
        send(as(anna), call(others)).andExpect(status().isNotFound());
        send(as(user(role(ro("activity", PermScope.ALL), rw("contact", PermScope.ALL)))), call(others)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACTIVITY_PERMISSION_DENIED"));
        send(anonymous(), call(others)).andExpect(status().isUnauthorized());
        send(withKey(apiKey(sales(PermScope.ALL))), call(others)).andExpect(status().isOk()).andExpect(jsonPath("$.source").value("api"));
    }

    @Test
    void onlyTheAuthorOrWhoWritesEverybodysChangesIt() throws Exception {
        User anna = user(sales(PermScope.ALL));
        Record contact = record("contact", anna, "firstName", "Mario");
        String id = logged(anna, contact);
        User colleague = user(role(rw("activity", PermScope.OWN), ro("contact", PermScope.ALL)));
        User manager = user(sales(PermScope.ALL));
        String change = "{\"subject\":\"Preventivo\",\"body\":\"\"}";

        mvc.perform(patch("/api/activities/{id}", id).with(as(colleague)).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACTIVITY_NOT_YOURS"));
        mvc.perform(delete("/api/activities/{id}", id).with(as(colleague))).andExpect(status().isForbidden());
        mvc.perform(patch("/api/activities/{id}", id).with(as(anna)).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subject").value("Preventivo"))
                .andExpect(jsonPath("$.body").value(nullValue())).andExpect(jsonPath("$.outcome").value("answered"));
        mvc.perform(delete("/api/activities/{id}", id).with(as(manager))).andExpect(status().isNoContent());
        mvc.perform(get("/api/activities/{id}", id).with(as(anna))).andExpect(status().isNotFound());
    }

    @Test
    void aMeetingHasOneOutcome() throws Exception {
        User anna = user(sales(PermScope.ALL));
        Record company = record("company", anna, "name", "Rossi");
        Record event = record("calendar_event", anna, "title", "Sopralluogo", "start", "2026-01-10T09:00:00Z", "company", company.getId().toString());
        String outcome = "{\"kind\":\"meeting\",\"outcome\":\"done\",\"eventId\":\"" + event.getId() + "\"}";

        String body = send(as(anna), outcome).andExpect(status().isOk())
                .andExpect(jsonPath("$.occurredAt").value("2026-01-10T09:00:00Z"))
                .andExpect(jsonPath("$.records", hasSize(2))).andReturn().getResponse().getContentAsString();
        send(as(anna), outcome).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACTIVITY_EVENT_TAKEN"));
        mvc.perform(delete("/api/activities/{id}", (String) JsonPath.read(body, "$.id")).with(as(anna))).andExpect(status().isNoContent());
        send(as(anna), outcome).andExpect(status().isOk());
        send(as(anna), outcome.replace("meeting", "call")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACTIVITY_EVENT_NOT_MEETING"));

        send(as(anna), "{\"kind\":\"meeting\",\"eventId\":\"" + company.getId() + "\"}").andExpect(status().isBadRequest());
        Record others = record("calendar_event", user(), "title", "Privato", "start", "2026-01-10T09:00:00Z");
        send(as(user(sales(PermScope.OWN))), "{\"kind\":\"meeting\",\"eventId\":\"" + others.getId() + "\"}").andExpect(status().isNotFound());
    }

    @Test
    void wrongValuesAreRefusedWithAReason() throws Exception {
        User anna = user(sales(PermScope.ALL));
        String about = "\"recordIds\":[\"" + record("contact", anna, "firstName", "Mario").getId() + "\"]";
        refused(anna, "ACTIVITY_KIND_UNKNOWN", "{\"kind\":\"fax\"," + about + "}");
        refused(anna, "ACTIVITY_CHANNEL_UNKNOWN", "{\"kind\":\"chat\",\"channel\":\"fax\"," + about + "}");
        refused(anna, "ACTIVITY_DIRECTION_UNKNOWN", "{\"kind\":\"chat\",\"direction\":\"up\"," + about + "}");
        refused(anna, "ACTIVITY_OUTCOME_UNKNOWN", "{\"kind\":\"call\",\"outcome\":\"boh\"," + about + "}");
        refused(anna, "ACTIVITY_WITHOUT_RECORDS", "{\"kind\":\"call\",\"recordIds\":[]}");
        refused(anna, "ACTIVITY_DURATION_INVALID", "{\"kind\":\"call\",\"durationMin\":-1," + about + "}");
        refused(anna, "ACTIVITY_TEXT_TOO_LONG", "{\"kind\":\"call\",\"subject\":\"" + "a".repeat(201) + "\"," + about + "}");
        refused(anna, "ACTIVITY_IN_FUTURE", "{\"kind\":\"call\",\"occurredAt\":\"" + Instant.now().plus(1, ChronoUnit.DAYS) + "\"," + about + "}");
    }

    private void refused(User who, String code, String json) throws Exception {
        send(as(who), json).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void itsFilesAreReadByWhoReadsIt() throws Exception {
        User anna = user(sales(PermScope.ALL));
        Record contact = record("contact", anna, "firstName", "Mario");
        String id = logged(anna, contact);
        MockMultipartFile photo = new MockMultipartFile("file", "a.jpg", "image/jpeg", "x".getBytes());
        User reader = user(role(ro("activity", PermScope.ALL), ro("contact", PermScope.ALL)));
        User stranger = user(sales(PermScope.OWN));

        mvc.perform(multipart("/api/files").file(photo).param("activityId", id).with(as(reader))).andExpect(status().isForbidden());
        mvc.perform(multipart("/api/files").file(photo).param("activityId", id).with(as(stranger))).andExpect(status().isNotFound());
        String file = JsonPath.read(mvc.perform(multipart("/api/files").file(photo).param("activityId", id).with(as(anna)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/files/{id}", file).with(as(reader))).andExpect(status().isOk());
        mvc.perform(get("/api/files/{id}", file).with(as(stranger))).andExpect(status().isNotFound());
        mvc.perform(get("/api/activities/{id}", id).with(as(reader))).andExpect(jsonPath("$.files[0].name").value("a.jpg"));
        mvc.perform(delete("/api/activities/{id}", id).with(as(anna))).andExpect(status().isNoContent());
        mvc.perform(get("/api/files/{id}", file).with(as(reader))).andExpect(status().isNotFound());
    }
}
