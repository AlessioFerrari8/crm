package app.crm.authz;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.services.ScopeFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Con "Solo i propri" il lavoro assegnato si legge e si modifica, ma resta di chi l'ha creato: solo lui lo elimina. */
class AssigneeAccessTest extends AbstractAuthzTest {

    private static final List<String> ASSIGNED = List.of("task", "project_task", "calendar_event", "ticket", "visit_report");

    @Autowired private JdbcTemplate jdbc;

    private User ownScope() {
        return user(role(ASSIGNED.stream().map(t -> rw(t, PermScope.OWN)).toArray(Perm[]::new)));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private Record assigned(String type, User owner, User assignee, Object... more) {
        List<Object> data = new ArrayList<>(List.of("assignee", assignee.getId().toString()));
        data.addAll(List.of(more));
        return record(type, owner, data.toArray());
    }

    @Test
    void everyAssignedTypeIsReadableByItsAssigneeOnly() throws Exception {
        User owner = ownScope(), assignee = ownScope(), third = ownScope();
        for (String type : ASSIGNED) {
            Record record = assigned(type, owner, assignee);
            String url = "/api/records/" + type + "/" + record.getId();
            mvc.perform(get(url).with(as(owner))).andExpect(status().isOk());
            mvc.perform(get(url).with(as(assignee))).andExpect(status().isOk());
            mvc.perform(get(url).with(as(third))).andExpect(status().isNotFound());
        }
    }

    @Test
    void closingAColleaguesTaskKeepsItsOwner() throws Exception {
        User owner = ownScope(), assignee = ownScope(), third = ownScope();
        Record task = assigned("task", owner, assignee, "title", "Chiamare", "status", "todo");
        String url = "/api/records/task/" + task.getId();
        String close = "{\"data\":{\"status\":\"done\"},\"ownerId\":\"" + assignee.getId() + "\"}";

        mvc.perform(json(patch(url), close).with(as(third))).andExpect(status().isNotFound());
        mvc.perform(json(patch(url), close).with(as(assignee))).andExpect(status().isOk());

        assertThat(reload(task).getStatus()).isEqualTo("done");
        assertThat(reload(task).getOwnerId()).isEqualTo(owner.getId());
        mvc.perform(json(post("/api/records/{id}/notes", task.getId()), "{\"body\":\"fatto\"}").with(as(assignee))).andExpect(status().isOk());
    }

    @Test
    void onlyTheOwnerDeletesRestoresAndPurges() throws Exception {
        User owner = ownScope(), assignee = ownScope(), third = ownScope();
        Record task = assigned("task", owner, assignee, "title", "Chiamare");
        String url = "/api/records/task/" + task.getId(), trash = "/api/records/task/trash/" + task.getId();

        mvc.perform(delete(url).with(as(third))).andExpect(status().isNotFound());
        mvc.perform(delete(url).header("Accept-Language", "it").with(as(assignee))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RECORD_DELETE_NOT_YOURS"));
        mvc.perform(json(post("/api/records/task/bulk"), "{\"ids\":[\"" + task.getId() + "\"],\"action\":\"DELETE\"}").with(as(assignee)))
                .andExpect(jsonPath("$.affected").value(0));
        mvc.perform(json(post("/api/records/task/bulk"),
                        "{\"ids\":[\"" + task.getId() + "\"],\"action\":\"UPDATE\",\"set\":{\"status\":\"done\"}}").with(as(assignee)))
                .andExpect(jsonPath("$.affected").value(1));
        assertThat(reload(task).isDeleted()).isFalse();

        mvc.perform(delete(url).with(as(owner))).andExpect(status().is2xxSuccessful());
        mvc.perform(get("/api/records/task/trash").with(as(assignee))).andExpect(jsonPath("$[*].id", contains(task.getId().toString())));
        mvc.perform(get("/api/records/task/trash").with(as(third))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(post(url + "/restore").with(as(assignee))).andExpect(status().isForbidden());
        mvc.perform(post(url + "/restore").with(as(third))).andExpect(status().isNotFound());
        mvc.perform(delete(trash).with(as(assignee))).andExpect(status().isForbidden());
        mvc.perform(delete(trash).with(as(owner))).andExpect(status().isNoContent());
    }

    @Test
    void aMergeNeedsToOwnTheRecordThatGoesToTheTrash() throws Exception {
        User owner = ownScope(), assignee = ownScope();
        Record mine = record("task", assignee, "title", "Mia"), theirs = assigned("task", owner, assignee, "title", "Sua");
        String body = "{\"fieldsFromLoser\":[]}";

        mvc.perform(json(post("/api/records/{w}/merge/{l}", mine.getId(), theirs.getId()), body).with(as(assignee))).andExpect(status().isForbidden());
        mvc.perform(json(post("/api/records/{w}/merge/{l}", theirs.getId(), mine.getId()), body).with(as(assignee))).andExpect(status().isOk());
    }

    @Test
    void listsSearchAndDuplicatesFollowTheSameRule() throws Exception {
        User owner = ownScope(), assignee = ownScope(), third = ownScope();
        String word = "z" + UUID.randomUUID().toString().replace("-", "");
        // un tipo senza questa regola, per lo stesso utente e la stessa ricerca
        User both = user(role(rw("task", PermScope.OWN), rw("lead", PermScope.OWN)));
        Record task = titled(assigned("task", owner, assignee), word + " uno");
        Record second = titled(assigned("task", owner, assignee), word + " due");
        Record forBoth = titled(assigned("task", owner, both), word + " tre");
        titled(record("lead", owner, "assignee", both.getId().toString()), word + " quattro");

        mvc.perform(json(post("/api/records/task/query"), "{\"q\":\"" + word + "\"}").with(as(assignee))).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].id", containsInAnyOrder(task.getId().toString(), second.getId().toString())));
        mvc.perform(get("/api/records/search").param("q", word).with(as(assignee))).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/records/search").param("q", word).with(as(both))).andExpect(jsonPath("$[*].id", contains(forBoth.getId().toString())));
        mvc.perform(get("/api/records/search").param("q", word).with(as(third))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/records/duplicates/task").with(as(assignee))).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/records/duplicates/task").with(as(third))).andExpect(jsonPath("$", hasSize(0)));
    }

    private Record titled(Record record, String title) {
        record.setTitle(title);
        return records.save(record);
    }

    // la regola è scritta due volte, in SQL e in Java: devono dare le stesse righe
    @Test
    void theQueryAndTheObjectAgreeOnRandomData() {
        Random random = new Random(20261227);
        User me = user(), other = user();
        Object[] values = {me.getId().toString(), other.getId().toString(), "", null, 12, List.of(me.getId().toString()), "me"};
        List<Record> all = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            Map<String, Object> data = new HashMap<>();
            if (random.nextInt(5) > 0) data.put("assignee", values[random.nextInt(values.length)]);
            if (random.nextInt(5) > 0) data.put("user", values[random.nextInt(values.length)]);
            Record r = record("task", List.of(me, other).get(random.nextInt(2)));
            if (random.nextInt(3) == 0) r.setOwnerId(null);
            r.setData(data);
            r.setDeleted(true);
            all.add(records.save(r));
        }
        List<UUID> ids = all.stream().map(Record::getId).toList();
        for (ScopeFilter filter : List.of(ScopeFilter.ALL, new ScopeFilter(me.getId(), List.of()),
                new ScopeFilter(me.getId(), List.of("assignee")), new ScopeFilter(me.getId(), List.of("assignee", "user")))) {
            assertThat(inDatabase(filter, ids)).containsExactlyInAnyOrderElementsOf(
                    all.stream().filter(filter::matches).map(Record::getId).toList());
        }
    }

    private List<UUID> inDatabase(ScopeFilter filter, List<UUID> ids) {
        List<Object> params = new ArrayList<>(List.of((Object) ids.toArray(UUID[]::new)));
        String where = filter.toSql("r", params);
        return jdbc.queryForList("SELECT r.id FROM record r WHERE r.id = ANY(?) AND " + where, UUID.class, params.toArray());
    }
}
