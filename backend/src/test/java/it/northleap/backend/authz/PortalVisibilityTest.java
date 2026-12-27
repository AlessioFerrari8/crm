package it.northleap.backend.authz;

import com.jayway.jsonpath.JsonPath;
import it.northleap.backend.entities.FileObject;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.RecordNote;
import it.northleap.backend.entities.User;
import it.northleap.backend.portal.PortalTokenService;
import it.northleap.backend.portal.PortalUser;
import it.northleap.backend.portal.PortalUserRepository;
import it.northleap.backend.repositories.RecordNoteRepository;
import it.northleap.backend.services.FileStorageService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Audit 8: nel portale il cliente vede quello che lo riguarda, mai le note e i file interni. */
class PortalVisibilityTest extends AbstractAuthzTest {

    @Autowired private PortalUserRepository portalUsers;
    @Autowired private PortalTokenService portalTokens;
    @Autowired private RecordNoteRepository notes;
    @Autowired private FileStorageService fileStorage;

    private PortalUser customer;
    private Record ticket;
    private User staff;

    @BeforeEach
    void openTicket() {
        String email = "c" + UUID.randomUUID().toString().replace("-", "") + "@cliente.com";
        Record contact = record("contact", null, "firstName", "Ada", "type", "private", "email", email);
        customer = new PortalUser();
        customer.setEmail(email);
        customer.setContactRecordId(contact.getId());
        customer = portalUsers.save(customer);
        ticket = record("ticket", null, "subject", "Aiuto", "status", "open", "contact", contact.getId().toString());
        staff = user(role(rw("ticket", PermScope.ALL), rw("quote", PermScope.ALL)));
    }

    private RequestPostProcessor asCustomer() {
        Cookie cookie = new Cookie(PortalTokenService.COOKIE, portalTokens.issue(customer));
        return request -> {
            request.setCookies(cookie);
            return anonymous().postProcessRequest(request);
        };
    }

    private RecordNote note(UUID author, String body, boolean customerVisible) {
        RecordNote note = new RecordNote();
        note.setRecordId(ticket.getId());
        note.setAuthorId(author);
        note.setAuthorName("Autore");
        note.setBody(body);
        note.setCustomerVisible(customerVisible);
        return notes.save(note);
    }

    private FileObject staffFile(UUID recordId, String name) {
        return fileStorage.store(new MockMultipartFile("file", name, "application/pdf", "x".getBytes()), staff.getId(), recordId);
    }

    @Test
    void internalNotesNeverReachTheCustomer() throws Exception {
        note(staff.getId(), "cliente moroso, non fare sconti", false);
        note(staff.getId(), "Ci stiamo lavorando", true);

        mvc.perform(get("/api/portal/tickets/{id}", ticket.getId()).with(asCustomer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages", hasSize(1)))
                .andExpect(jsonPath("$.messages[0].body").value("Ci stiamo lavorando"))
                .andExpect(jsonPath("$.messages[0].mine").value(false))
                .andExpect(content().string(not(containsString("moroso"))));
        mvc.perform(get("/api/portal/tickets").with(asCustomer())).andExpect(content().string(not(containsString("moroso"))));
    }

    @Test
    void theCustomerSeesTheirOwnMessagesInOrder() throws Exception {
        // scritta dal cliente prima che le note avessero il segno "visibile"
        note(customer.getId(), "messaggio vecchio", false);
        mvc.perform(post("/api/portal/tickets/{id}/messages", ticket.getId()).with(asCustomer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"messaggio nuovo\"}")).andExpect(status().isOk());

        mvc.perform(get("/api/portal/tickets/{id}", ticket.getId()).with(asCustomer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[*].body", contains("messaggio vecchio", "messaggio nuovo")))
                .andExpect(jsonPath("$.messages[*].mine", contains(true, true)));
    }

    @Test
    void aReplyReopensTheTicketInTheColumnAndInItsData() throws Exception {
        ticket.setStatus("resolved");
        ticket.getData().put("status", "resolved");
        records.save(ticket);

        mvc.perform(post("/api/portal/tickets/{id}/messages", ticket.getId()).with(asCustomer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"ancora rotto\"}")).andExpect(status().isOk());

        assertEquals("open", reload(ticket).getStatus());
        assertEquals("open", reload(ticket).getData().get("status"));
    }

    @Test
    void aTicketOpenedFromThePortalShowsItsText() throws Exception {
        String id = JsonPath.read(mvc.perform(post("/api/portal/tickets").with(asCustomer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"Nuovo\",\"description\":\"non si accende\"}")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/portal/tickets/{id}", id).with(asCustomer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("non si accende"));
    }

    @Test
    void aNoteWithoutAuthorDoesNotBreakTheTicket() throws Exception {
        note(null, "scritta da un'automazione", true);

        mvc.perform(get("/api/portal/tickets/{id}", ticket.getId()).with(asCustomer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].mine").value(false));
    }

    @Test
    void internalFilesAreNeitherListedNorServedById() throws Exception {
        FileObject internal = staffFile(ticket.getId(), "margini-interni.pdf");
        Record quote = record("quote", null, "number", "P1", "status", "sent", "contact", customer.getContactRecordId().toString());
        FileObject onQuote = staffFile(quote.getId(), "costi-interni.pdf");

        mvc.perform(get("/api/portal/tickets/{id}", ticket.getId()).with(asCustomer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.files", hasSize(0)))
                .andExpect(content().string(not(containsString("margini"))));
        mvc.perform(get("/api/portal/files/{id}", internal.getId()).with(asCustomer())).andExpect(status().isNotFound());
        mvc.perform(get("/api/portal/files/{id}", onQuote.getId()).with(asCustomer())).andExpect(status().isNotFound());
    }

    @Test
    void staffCanShareAFileWithTheCustomer() throws Exception {
        FileObject file = staffFile(ticket.getId(), "manuale.pdf");

        mvc.perform(patch("/api/files/{id}", file.getId()).with(as(user(role(ro("ticket", PermScope.ALL)))))
                .contentType(MediaType.APPLICATION_JSON).content("{\"customerVisible\":true}")).andExpect(status().isForbidden());
        mvc.perform(patch("/api/files/{id}", file.getId()).with(as(staff))
                .contentType(MediaType.APPLICATION_JSON).content("{\"customerVisible\":true}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.customerVisible").value(true));
        String uploaded = JsonPath.read(mvc.perform(multipart("/api/files")
                        .file(new MockMultipartFile("file", "listino.pdf", "application/pdf", "x".getBytes()))
                        .param("recordId", ticket.getId().toString()).param("customerVisible", "true").with(as(staff)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/portal/tickets/{id}", ticket.getId()).with(asCustomer()))
                .andExpect(jsonPath("$.files[*].name", hasItem("manuale.pdf")))
                .andExpect(jsonPath("$.files[*].name", hasItem("listino.pdf")));
        mvc.perform(get("/api/portal/files/{id}", file.getId()).with(asCustomer())).andExpect(status().isOk());
        mvc.perform(get("/api/portal/files/{id}", uploaded).with(asCustomer())).andExpect(status().isOk());
    }

    @Test
    void aFileUploadedByTheCustomerIsTheirs() throws Exception {
        FileObject own = fileStorage.store(new MockMultipartFile("file", "foto.png", "image/png", "x".getBytes()),
                customer.getId(), ticket.getId());

        mvc.perform(get("/api/portal/tickets/{id}", ticket.getId()).with(asCustomer()))
                .andExpect(jsonPath("$.files[*].name", contains("foto.png")));
        mvc.perform(get("/api/portal/files/{id}", own.getId()).with(asCustomer())).andExpect(status().isOk());
    }

    @Test
    void draftsAreNotServedByIdAndOnlySentQuotesAreAccepted() throws Exception {
        String me = customer.getContactRecordId().toString();
        Record draft = record("quote", null, "number", "P2", "status", "draft", "contact", me);
        Record neverSent = record("quote", null, "number", "P3", "status", "created", "contact", me);
        Record rejected = record("quote", null, "number", "P4", "status", "rejected", "contact", me);
        Record sent = record("quote", null, "number", "P5", "status", "sent", "contact", me, "sentAt", Instant.now().toString());

        Record expired = record("quote", null, "number", "P6", "status", "sent", "contact", me, "validUntil", "2020-01-31");
        Record odd = record("quote", null, "number", "P7", "status", "sent", "contact", me, "validUntil", "un mese");

        for (Record hidden : new Record[]{draft, neverSent}) {
            mvc.perform(get("/api/portal/documents/{id}/pdf", hidden.getId()).with(asCustomer())).andExpect(status().isNotFound());
            mvc.perform(post("/api/portal/quotes/{id}/accept", hidden.getId()).with(asCustomer())).andExpect(status().isNotFound());
            mvc.perform(get("/api/portal/documents").with(asCustomer()))
                    .andExpect(jsonPath("$[*].id", not(hasItem(hidden.getId().toString()))));
        }
        mvc.perform(post("/api/portal/quotes/{id}/accept", rejected.getId()).with(asCustomer())).andExpect(status().isBadRequest());
        assertEquals("rejected", reload(rejected).getStatus());

        String acceptable = "$[?(@.id=='%s')].acceptable";
        mvc.perform(get("/api/portal/documents").with(asCustomer()))
                .andExpect(jsonPath(acceptable.formatted(rejected.getId())).value(false))
                .andExpect(jsonPath(acceptable.formatted(expired.getId())).value(false))
                .andExpect(jsonPath(acceptable.formatted(odd.getId())).value(true))
                .andExpect(jsonPath(acceptable.formatted(sent.getId())).value(true));
        mvc.perform(post("/api/portal/quotes/{id}/accept", expired.getId()).with(asCustomer())).andExpect(status().isBadRequest());
        mvc.perform(post("/api/portal/quotes/{id}/accept", sent.getId()).with(asCustomer())).andExpect(status().isNoContent());
        assertEquals("accepted", reload(sent).getStatus());
    }
}
