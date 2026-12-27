package it.northleap.backend.today;

import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import it.northleap.backend.entities.Workspace;
import it.northleap.backend.repositories.WorkspaceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.Instant;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TodayControllerTest extends WebTestBase {

    @Autowired private WorkspaceRepository workspaces;

    @Test
    void anonymousIsRefused() throws Exception {
        mvc.perform(get("/api/today")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/today/late")).andExpect(status().isUnauthorized());
    }

    @Test
    void aTaskIsListedAndLeavesWhenClosed() throws Exception {
        User me = user("Giulia Neri", role(rw("task", PermScope.OWN)));
        Record task = record("task", me, "title", "Richiamare", "dueDate", Instant.now().toString(), "status", "todo");

        mvc.perform(get("/api/today").with(as(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.greetingName").value("Giulia"))
                .andExpect(jsonPath("$.date").exists())
                .andExpect(jsonPath("$.blocks[*].key", contains("today")))
                .andExpect(jsonPath("$.blocks[0].items[0].title").value("Richiamare"))
                .andExpect(jsonPath("$.blocks[0].items[0].canComplete").value(true))
                .andExpect(jsonPath("$.blocks[0].items[0].status").value("todo"))
                .andExpect(jsonPath("$.money").value(nullValue()))
                .andExpect(jsonPath("$.firstSteps").value(nullValue()))
                .andExpect(jsonPath("$.canCreate", contains("task")));

        // la spunta della pagina: un PATCH con il solo stato
        mvc.perform(patch("/api/records/task/" + task.getId()).with(as(me))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"data\":{\"status\":\"done\"}}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/today").with(as(me))).andExpect(jsonPath("$.blocks", empty()));
        assertEquals("Richiamare", records.findById(task.getId()).orElseThrow().getData().get("title"));
    }

    @Test
    void aKeyWithoutPermissionsGetsAnEmptyPage() throws Exception {
        mvc.perform(get("/api/today").with(withKey(apiKey(null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocks", empty()))
                .andExpect(jsonPath("$.money").value(nullValue()))
                .andExpect(jsonPath("$.firstSteps").value(nullValue()));
    }

    @Test
    void anUnknownListIsNotFound() throws Exception {
        mvc.perform(get("/api/today/niente").with(as(user("Marco")))).andExpect(status().isNotFound());
    }

    @Test
    void firstStepsAreForWhoSetsTheProgramUpAndTickFromRealData() throws Exception {
        User admin = user("Capo", systemRole("admin"));
        User member = user("Socio", systemRole("member"));
        mvc.perform(get("/api/today").with(as(member))).andExpect(jsonPath("$.firstSteps").value(nullValue()));

        Workspace workspace = workspaces.findTopByOrderByCreatedAtAsc().orElseGet(() -> {
            Workspace created = new Workspace();
            created.setName("Ditta di prova");
            return workspaces.save(created);
        });
        String vat = workspace.getVatNumber();
        try {
            workspace.setVatNumber(null);
            workspaces.save(workspace);
            mvc.perform(get("/api/today").with(as(admin)))
                    .andExpect(jsonPath("$.firstSteps[*].key", contains("company", "customer", "quote", "colleague")))
                    .andExpect(jsonPath("$.firstSteps[0].done").value(false))
                    .andExpect(jsonPath("$.firstSteps[0].route").value("/settings/company"))
                    .andExpect(jsonPath("$.firstSteps[3].done").value(true));

            workspace = workspaces.findById(workspace.getId()).orElseThrow();
            workspace.setVatNumber("01234567890");
            workspaces.save(workspace);
            record("contact", admin, "name", "Primo cliente");
            record("quote", admin, "number", "P-1");
            // tutto fatto: il riquadro non c'è più
            mvc.perform(get("/api/today").with(as(admin)))
                    .andExpect(jsonPath("$.firstSteps").value(nullValue()))
                    .andExpect(jsonPath("$.canCreate", hasItem("quote")))
                    .andExpect(jsonPath("$.canCreate", not(empty())));
        } finally {
            Workspace restore = workspaces.findById(workspace.getId()).orElseThrow();
            restore.setVatNumber(vat);
            workspaces.save(restore);
        }
    }
}
