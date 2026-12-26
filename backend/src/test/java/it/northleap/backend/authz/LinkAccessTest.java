package it.northleap.backend.authz;

import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.RecordLink;
import it.northleap.backend.entities.Role;
import it.northleap.backend.entities.User;
import it.northleap.backend.repositories.RecordLinkRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Audit 5 e 6: collegare un record non deve equivalere a leggerlo. */
class LinkAccessTest extends AbstractAuthzTest {

    @Autowired private RecordLinkRepository links;

    private RecordLink link(Record source, Record target, String key) {
        RecordLink link = new RecordLink();
        link.setSource(source);
        link.setTarget(target);
        link.setRelationKey(key);
        return links.save(link);
    }

    private ResultActions connect(User user, Record source, UUID target, String key) throws Exception {
        return mvc.perform(post("/api/records/{id}/links", source.getId()).with(as(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetId\":\"" + target + "\",\"relationKey\":\"" + key + "\"}"));
    }

    private ResultActions save(User user, String type, UUID id, String data) throws Exception {
        var request = id == null ? post("/api/records/" + type) : patch("/api/records/" + type + "/" + id);
        return mvc.perform(request.with(as(user)).contentType(MediaType.APPLICATION_JSON).content("{\"data\":" + data + "}"));
    }

    @Test
    void linkedRecordsAreListedOnlyWhenReadable() throws Exception {
        User me = user(role(rw("lead", PermScope.OWN), ro("company", PermScope.ALL)));
        Record lead = record("lead", me, "name", "Mio");
        Record company = record("company", null, "name", "Visibile");
        Record secretProduct = record("product", null, "name", "Nessun permesso sul tipo");
        Record otherLead = record("lead", user(), "name", "Di un altro");
        link(lead, company, "related");
        link(lead, secretProduct, "related");
        link(otherLead, lead, "related");

        mvc.perform(get("/api/records/{id}/links", lead.getId()).with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].target.id", containsInAnyOrder(company.getId().toString())));
        mvc.perform(get("/api/records/lead/{id}", lead.getId()).with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$.outgoing[*].target.id", containsInAnyOrder(company.getId().toString())))
                .andExpect(jsonPath("$.incoming", hasSize(0)));
    }

    @Test
    void linksOfAnUnreadableRecordAreNotListed() throws Exception {
        Record lead = record("lead", user(), "name", "Di un altro");

        mvc.perform(get("/api/records/{id}/links", lead.getId()).with(as(user(role(rw("lead", PermScope.OWN))))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/records/{id}/links", lead.getId()).with(as(user(role(ro("product", PermScope.ALL))))))
                .andExpect(status().isForbidden());
    }

    @Test
    void linkingNeedsAWritableSourceAndAReadableTarget() throws Exception {
        User me = user(role(rw("lead", PermScope.OWN), ro("company", PermScope.ALL)));
        Record mine = record("lead", me, "name", "Mio");
        Record theirs = record("lead", user(), "name", "Di un altro");
        Record company = record("company", null, "name", "Visibile");
        Record product = record("product", null, "name", "Senza permesso");
        Record trashed = record("company", null, "name", "Cestinata");
        trashed.setDeleted(true);
        records.save(trashed);

        connect(me, theirs, company.getId(), "related").andExpect(status().isForbidden());
        connect(me, mine, theirs.getId(), "related").andExpect(status().isNotFound());
        connect(me, mine, product.getId(), "related").andExpect(status().isForbidden());
        connect(me, mine, trashed.getId(), "related").andExpect(status().isNotFound());
        connect(me, mine, company.getId(), "related").andExpect(status().isOk());
        assertEquals(1, links.findBySource_Id(mine.getId()).size());
    }

    @Test
    void linkOnADeclaredFieldRespectsItsTargetType() throws Exception {
        User me = user(role(rw("contact", PermScope.ALL), rw("company", PermScope.ALL), rw("lead", PermScope.ALL)));
        Record contact = record("contact", me, "firstName", "Ada", "type", "private");
        Record lead = record("lead", me, "name", "Un lead");
        Record company = record("company", me, "name", "Un'azienda");

        connect(me, contact, lead.getId(), "contact.company").andExpect(status().isBadRequest());
        connect(me, contact, company.getId(), "contact.company").andExpect(status().isOk());
    }

    @Test
    void onlyTheOwnerRemovesALinkUnderOwnScope() throws Exception {
        Role own = role(rw("lead", PermScope.OWN));
        User me = user(own);
        Record lead = record("lead", me, "name", "Mio");
        RecordLink link = link(lead, record("lead", me, "name", "Altro mio"), "related");

        mvc.perform(delete("/api/records/{id}/links/{link}", lead.getId(), link.getId()).with(as(user(own))))
                .andExpect(status().isForbidden());
        assertTrue(links.existsById(link.getId()));
        mvc.perform(delete("/api/records/{id}/links/{link}", lead.getId(), link.getId()).with(as(me)))
                .andExpect(status().isNoContent());
    }

    @Test
    void relationFieldsOnlyAcceptReadableRecordsOfTheRightType() throws Exception {
        User me = user(role(rw("contact", PermScope.ALL), rw("company", PermScope.OWN), ro("lead", PermScope.ALL)));
        Record theirs = record("company", user(), "name", "Di un altro");
        Record lead = record("lead", null, "name", "Tipo sbagliato");
        Record mine = record("company", me, "name", "Mia");
        String person = "{\"firstName\":\"Ada\",\"type\":\"private\",\"company\":\"%s\"}";

        save(me, "contact", null, person.formatted(theirs.getId())).andExpect(status().isBadRequest());
        save(me, "contact", null, person.formatted(lead.getId())).andExpect(status().isBadRequest());
        save(me, "contact", null, person.formatted(UUID.randomUUID())).andExpect(status().isBadRequest());
        save(me, "contact", null, person.formatted(mine.getId())).andExpect(status().isOk());

        Record contact = record("contact", me, "firstName", "Ada", "type", "private");
        save(me, "contact", contact.getId(), "{\"company\":\"" + theirs.getId() + "\"}").andExpect(status().isBadRequest());
        mvc.perform(post("/api/records/contact/bulk").with(as(me)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"ids\":[\"" + contact.getId() + "\"],\"action\":\"UPDATE\",\"set\":{\"company\":\"" + theirs.getId() + "\"}}"))
                .andExpect(status().isBadRequest());
        assertEquals(null, reload(contact).getData().get("company"));
    }

    @Test
    void anExistingRelationDoesNotBlockOtherEdits() throws Exception {
        User me = user(role(rw("contact", PermScope.ALL)));
        // collegata da un admin: chi modifica il contatto non vede le aziende
        Record company = record("company", user(), "name", "Non visibile");
        Record contact = record("contact", me, "firstName", "Ada", "type", "private", "company", company.getId().toString());
        link(contact, company, "contact.company");

        save(me, "contact", contact.getId(), "{\"phone\":\"0464 000000\",\"company\":\"" + company.getId() + "\"}")
                .andExpect(status().isOk());
        assertEquals("0464 000000", reload(contact).getData().get("phone"));
        assertEquals(1, links.findBySource_Id(contact.getId()).size());
    }
}
