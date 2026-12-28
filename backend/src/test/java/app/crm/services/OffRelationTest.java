package app.crm.services;

import app.crm.authz.AbstractAuthzTest;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.modules.ModuleService;
import app.crm.modules.AppModuleRepository;
import app.crm.repositories.FieldDefRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OffRelationTest extends AbstractAuthzTest {

    @Autowired private FieldDefRepository fields;
    @Autowired private RecordsService recordsService;
    @Autowired private ModuleService modules;
    @Autowired private AppModuleRepository rows;

    private User admin;

    @AfterEach
    void everythingOnAgain() {
        rows.deleteAll();
        modules.refresh();
    }

    private void switchOffProjects() throws Exception {
        mvc.perform(put("/api/modules/projects").with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isOk());
    }

    // il modulo non mostra il campo, quindi nessuno può riempirlo. Il valore che c'era resta
    @Test
    void aRequiredRelationTowardsATypeThatIsOffIsNotAsked() throws Exception {
        admin = user(systemRole("admin"));
        ObjectType company = objectTypes.findByKey("company").orElseThrow();
        FieldDef field = new FieldDef();
        field.setObjectType(company);
        field.setKey("cantiere_richiesto");
        field.setLabel("Cantiere");
        field.setType(FieldType.RELATION);
        field.setRequired(true);
        field.setConfig(Map.of("targetObject", "project", "multiple", false));
        field = fields.save(field);
        try {
            Record project = record("project", admin, "name", "Spento collegato");
            Record linked = record("company", admin, "name", "Collegata", "cantiere_richiesto", project.getId().toString());
            switchOffProjects();

            UpsertRecordDto dto = new UpsertRecordDto();
            dto.setData(new HashMap<>(Map.of("name", "Senza cantiere")));
            Record created = recordsService.create(actor(admin), "company", dto, null);
            UpsertRecordDto change = new UpsertRecordDto();
            change.setData(new HashMap<>(Map.of("name", "Rinominata")));
            recordsService.update(actor(admin), "company", linked.getId(), change, null);

            assertThat(created.getData()).doesNotContainKey("cantiere_richiesto");
            assertThat(reload(linked).getData()).containsEntry("cantiere_richiesto", project.getId().toString());
        } finally {
            fields.delete(field);
        }
    }
}
