package it.northleap.backend.authz;

import com.jayway.jsonpath.JsonPath;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.Role;
import it.northleap.backend.entities.User;
import it.northleap.backend.entities.Workspace;
import it.northleap.backend.repositories.WorkspaceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Audit 4: gli allegati seguono i permessi del record, i file sciolti sono di chi li ha caricati. */
class FileAccessTest extends AbstractAuthzTest {

    @Autowired private WorkspaceRepository workspaces;

    private ResultActions upload(User user, UUID recordId) throws Exception {
        var request = multipart("/api/files").file(new MockMultipartFile("file", "a.pdf", "application/pdf", "x".getBytes()));
        if (recordId != null) request.param("recordId", recordId.toString());
        return mvc.perform(request.with(as(user)));
    }

    private String uploaded(User user, UUID recordId) throws Exception {
        return JsonPath.read(upload(user, recordId).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(), "$.id");
    }

    @Test
    void attachmentsFollowTheRecordPermissions() throws Exception {
        User owner = user(role(rw("lead", PermScope.OWN)));
        Record lead = record("lead", owner, "name", "Con allegato");
        String file = uploaded(owner, lead.getId());

        User sameModuleOtherOwner = user(role(rw("lead", PermScope.OWN)));
        User noPermission = user(role(rw("product", PermScope.ALL)));

        mvc.perform(get("/api/files").param("recordId", lead.getId().toString()).with(as(sameModuleOtherOwner))).andExpect(status().isNotFound());
        mvc.perform(get("/api/files/{id}", file).with(as(sameModuleOtherOwner))).andExpect(status().isNotFound());
        upload(sameModuleOtherOwner, lead.getId()).andExpect(status().isForbidden());

        mvc.perform(get("/api/files").param("recordId", lead.getId().toString()).with(as(noPermission))).andExpect(status().isForbidden());
        mvc.perform(get("/api/files/{id}", file).with(as(noPermission))).andExpect(status().isForbidden());
        upload(noPermission, lead.getId()).andExpect(status().isForbidden());

        mvc.perform(get("/api/files").param("recordId", lead.getId().toString()).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(file));
        mvc.perform(get("/api/files/{id}", file).with(as(owner))).andExpect(status().isOk());
    }

    @Test
    void readOnlyUsersDownloadButDoNotUpload() throws Exception {
        Record lead = record("lead", user(), "name", "Con allegato");
        String file = uploaded(user(role(rw("lead", PermScope.ALL))), lead.getId());
        User reader = user(role(ro("lead", PermScope.ALL)));

        mvc.perform(get("/api/files/{id}", file).with(as(reader))).andExpect(status().isOk());
        upload(reader, lead.getId()).andExpect(status().isForbidden());
    }

    @Test
    void fileWithoutRecordBelongsToItsUploaderAndAdmins() throws Exception {
        Role any = role(rw("lead", PermScope.ALL));
        User uploader = user(any);
        String file = uploaded(uploader, null);

        mvc.perform(get("/api/files/{id}", file).with(as(uploader))).andExpect(status().isOk());
        mvc.perform(get("/api/files/{id}", file).with(as(user(any)))).andExpect(status().isNotFound());
        mvc.perform(get("/api/files/{id}", file).with(as(user(systemRole("manager"))))).andExpect(status().isNotFound());
        mvc.perform(get("/api/files/{id}", file).with(as(user(systemRole("admin"))))).andExpect(status().isOk());
        mvc.perform(get("/api/files/{id}", file).with(as(user(systemRole("owner"))))).andExpect(status().isOk());
    }

    @Test
    void workspaceLogoStaysReadableByEveryone() throws Exception {
        Record asset = record("digital_asset", user(), "name", "Logo");
        String file = uploaded(user(role(rw("digital_asset", PermScope.ALL))), asset.getId());
        User nobody = user(role());
        mvc.perform(get("/api/files/{id}", file).with(as(nobody))).andExpect(status().isForbidden());

        Workspace workspace = workspaces.findTopByOrderByCreatedAtAsc().orElseGet(() -> {
            Workspace created = new Workspace();
            created.setName("Prova");
            created.setOnboarded(true);
            return created;
        });
        workspace.setLogoUrl("/api/files/" + file);
        workspaces.save(workspace);

        mvc.perform(get("/api/files/{id}", file).with(as(nobody))).andExpect(status().isOk());
    }
}
