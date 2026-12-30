package app.crm.authz;

import com.jayway.jsonpath.JsonPath;
import app.crm.dtos.CreateNoteDto;
import app.crm.entities.DocumentLine;
import app.crm.entities.EInvoice;
import app.crm.entities.EInvoiceStatus;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.RecordNote;
import app.crm.entities.Tag;
import app.crm.entities.TimeEntry;
import app.crm.entities.User;
import app.crm.repositories.AuditLogRepository;
import app.crm.repositories.DocumentLineRepository;
import app.crm.repositories.EInvoiceRepository;
import app.crm.repositories.TagRepository;
import app.crm.repositories.TimeEntryRepository;
import app.crm.services.NotesService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Audit 9: note, tag, righe, ore, cestino, fatture elettroniche e conversioni seguono lo scope del record. */
class RecordPathsTest extends AbstractAuthzTest {

    @Autowired private TagRepository tags;
    @Autowired private TimeEntryRepository timeEntries;
    @Autowired private EInvoiceRepository eInvoices;
    @Autowired private DocumentLineRepository lines;
    @Autowired private NotesService notesService;
    @Autowired private AuditLogRepository audit;

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void notesFollowTheRecordScope() throws Exception {
        User me = user(role(rw("lead", PermScope.OWN)));
        Record mine = record("lead", me, "name", "Mio");
        Record theirs = record("lead", user(), "name", "Altrui");

        mvc.perform(get("/api/records/{id}/notes", theirs.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(json(post("/api/records/{id}/notes", theirs.getId()), "{\"body\":\"ciao\"}").with(as(me)))
                .andExpect(status().isNotFound());
        mvc.perform(json(post("/api/records/{id}/notes", mine.getId()), "{\"body\":\"ciao\"}").with(as(me)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/records/{id}/notes", mine.getId()).with(as(me))).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void ownNotesAreDeletedOnlyWithWriteAccess() throws Exception {
        User me = user(role(rw("lead", PermScope.OWN)));
        Record lead = record("lead", me, "name", "Mio");
        String created = mvc.perform(json(post("/api/records/{id}/notes", lead.getId()), "{\"body\":\"ciao\"}").with(as(me)))
                .andReturn().getResponse().getContentAsString();
        String note = com.jayway.jsonpath.JsonPath.read(created, "$.id");

        // il record passa a un collega: la nota resta nella sua cronologia
        lead.setOwnerId(user().getId());
        records.save(lead);
        mvc.perform(delete("/api/records/{id}/notes/{note}", lead.getId(), note).with(csrf()).with(as(me)))
                .andExpect(status().isNotFound());

        lead.setOwnerId(me.getId());
        records.save(lead);
        mvc.perform(delete("/api/records/{id}/notes/{note}", lead.getId(), note).with(csrf()).with(as(me)))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void aMailReplyIsNeverLostToScope() {
        // il proprietario predefinito della casella ha scope OWN e il ticket è passato a un collega
        User mailboxOwner = user(role(rw("ticket", PermScope.OWN)));
        Record ticket = record("ticket", user(), "subject", "Aiuto", "status", "open", "fromEmail", "cliente@test.com");
        CreateNoteDto dto = new CreateNoteDto();
        dto.setBody("Da cliente@test.com:\nancora rotto");

        RecordNote fromCustomer = notesService.createFromMail(actor(mailboxOwner), ticket, "Cliente@test.com", dto);
        RecordNote fromSomeoneElse = notesService.createFromMail(actor(mailboxOwner), ticket, "collega@test.com", dto);

        assertTrue(fromCustomer.isCustomerVisible(), "il cliente rivede nel portale quello che ha scritto lui");
        assertFalse(fromSomeoneElse.isCustomerVisible(), "il resto rimane interno");
    }

    @Test
    void tagsFollowTheRecordScope() throws Exception {
        User me = user(role(rw("lead", PermScope.OWN)));
        Record mine = record("lead", me, "name", "Mio");
        Record theirs = record("lead", user(), "name", "Altrui");
        Tag tag = new Tag();
        tag.setName("t" + UUID.randomUUID().toString().substring(0, 8));
        tag.setColor("#112233");
        tag = tags.save(tag);
        User admin = user(systemRole("admin"));
        for (Record r : List.of(mine, theirs)) {
            mvc.perform(put("/api/records/{id}/tags/{tag}", r.getId(), tag.getId()).with(as(admin))).andExpect(status().isNoContent());
        }

        mvc.perform(get("/api/records/{id}/tags", theirs.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(put("/api/records/{id}/tags/{tag}", theirs.getId(), tag.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/records/{id}/tags/{tag}", theirs.getId(), tag.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(get("/api/tags/{id}/records", tag.getId()).with(as(me)))
                .andExpect(jsonPath("$[*].id", containsInAnyOrder(mine.getId().toString())));
        mvc.perform(get("/api/records/tags").param("ids", mine.getId().toString(), theirs.getId().toString()).with(as(me)))
                .andExpect(jsonPath("$['" + mine.getId() + "']", hasSize(1)))
                .andExpect(jsonPath("$['" + theirs.getId() + "']").doesNotExist());
    }

    @Test
    void viewersDoNotCreateTagsAndAdminsCanDeleteSharedOnes() throws Exception {
        String name = "t" + UUID.randomUUID().toString().substring(0, 8);
        String body = "{\"name\":\"" + name + "\",\"color\":\"#112233\",\"isPrivate\":false}";

        mvc.perform(json(post("/api/tags"), body).with(as(user(systemRole("viewer"))))).andExpect(status().isForbidden());
        User member = user(role(rw("lead", PermScope.OWN)));
        String id = JsonPath.read(mvc.perform(json(post("/api/tags"), body).with(as(member))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(delete("/api/tags/{id}", id).with(as(member))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/tags/{id}", id).with(as(user(systemRole("admin"))))).andExpect(status().isNoContent());
    }

    @Test
    void theAcceptTokenNeverReachesWhoReadsTheQuote() throws Exception {
        User reader = user(role(ro("quote", PermScope.ALL), ro("chart", PermScope.ALL)));
        String token = "segreto-" + UUID.randomUUID();
        Record quote = record("quote", user(), "number", "2026-9", "acceptToken", token, "acceptIp", "203.0.113.9");

        mvc.perform(get("/api/records/quote/{id}", quote.getId()).with(as(reader))).andExpect(status().isOk())
                .andExpect(jsonPath("$.record.data.number").value("2026-9"))
                .andExpect(content().string(not(containsString(token)))).andExpect(content().string(not(containsString("203.0.113.9"))));
        mvc.perform(get("/api/records/quote").with(as(reader))).andExpect(status().isOk())
                .andExpect(content().string(containsString("2026-9"))).andExpect(content().string(not(containsString(token))));
        // con "comincia con" si indovinerebbe un carattere alla volta
        String filter = "{\"filter\":{\"combinator\":\"and\",\"conditions\":[{\"field\":\"acceptToken\",\"op\":\"startsWith\",\"value\":\"s\"}]}}";
        mvc.perform(json(post("/api/records/quote/query"), filter).with(as(reader))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILTER_FIELD_UNKNOWN"));
        String report = "{\"objectKey\":\"quote\",\"rows\":[{\"field\":\"acceptToken\"}],\"metrics\":[{\"aggregate\":\"COUNT\"}]}";
        mvc.perform(json(post("/api/reports/run"), report).with(as(reader))).andExpect(status().isBadRequest());
        mvc.perform(json(post("/api/reports/run"), report.replace("acceptToken", "number")).with(as(reader))).andExpect(status().isOk());
        // nel database resta: il link del cliente deve funzionare
        assertEquals(token, reload(quote).getData().get("acceptToken"));
    }

    // chi gestisce gli utenti legge il registro, ma con quel codice si accetta il preventivo al posto del cliente
    @Test
    void theAuditLogLeavesHiddenFieldsOutOfTheAnswerOnly() throws Exception {
        User admin = user(systemRole("admin"));
        Record quote = record("quote", admin, "number", "2026-10", "status", "draft");
        mvc.perform(post("/api/quotes/{id}/accept-link", quote.getId()).with(as(admin))).andExpect(status().isOk());
        String token = (String) reload(quote).getData().get("acceptToken");

        mvc.perform(get("/api/logs").param("resourceId", quote.getId().toString()).with(as(admin))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.action == 'update')].diff.after.sentAt", hasSize(1)))
                .andExpect(content().string(not(containsString("acceptToken")))).andExpect(content().string(not(containsString(token))));
        assertTrue(audit.findTop100ByResourceIdOrderByCreatedAtDesc(quote.getId().toString()).stream()
                .anyMatch(l -> String.valueOf(l.getDiff()).contains(token)), "quello salvato resta intero");
    }

    @Test
    void documentLinesFollowTheRecordScopeAndCheckTypes() throws Exception {
        User me = user(role(rw("quote", PermScope.OWN), rw("lead", PermScope.OWN), rw("product", PermScope.OWN)));
        Record mine = record("quote", me, "number", "2026-1");
        Record theirs = record("quote", user(), "number", "2026-2");
        Record lead = record("lead", me, "name", "Non e' un documento");
        Record product = record("product", me, "name", "Articolo mio");
        Record hiddenProduct = record("product", user(), "name", "Articolo altrui");
        Record vat = records.findAll().stream().filter(r -> "IVA 22%".equals(r.getTitle())).findFirst().orElseThrow();
        String line = "[{\"kind\":\"PRODUCT\",\"description\":\"x\",\"quantity\":1,\"unitPrice\":10,\"discountType\":\"PERCENT\",\"productId\":%s,\"vatRateId\":%s}]";
        String plain = line.formatted("null", "null");

        mvc.perform(get("/api/records/{id}/lines", theirs.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(json(put("/api/records/{id}/lines", theirs.getId()), plain).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(json(put("/api/records/{id}/lines", lead.getId()), plain).with(as(me))).andExpect(status().isBadRequest());
        assertNull(reload(lead).getData().get("total"));

        // articolo non leggibile, articolo che non è un articolo, aliquota che non è un'aliquota
        mvc.perform(json(put("/api/records/{id}/lines", mine.getId()), line.formatted("\"" + hiddenProduct.getId() + "\"", "null")).with(as(me)))
                .andExpect(status().isBadRequest());
        mvc.perform(json(put("/api/records/{id}/lines", mine.getId()), line.formatted("\"" + lead.getId() + "\"", "null")).with(as(me)))
                .andExpect(status().isBadRequest());
        mvc.perform(json(put("/api/records/{id}/lines", mine.getId()), line.formatted("null", "\"" + lead.getId() + "\"")).with(as(me)))
                .andExpect(status().isBadRequest());

        // l'aliquota è una tabella di sistema: si usa anche senza permesso su vat_rate
        mvc.perform(json(put("/api/records/{id}/lines", mine.getId()),
                        line.formatted("\"" + product.getId() + "\"", "\"" + vat.getId() + "\"")).with(as(me)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].productLabel").value("Articolo mio"))
                .andExpect(jsonPath("$[0].vatPercent").value(22));
    }

    @Test
    void resavingLinesKeepsAnArticleTheEditorCannotSee() throws Exception {
        User me = user(role(rw("quote", PermScope.OWN)));
        Record mine = record("quote", me, "number", "2026-3");
        Record product = record("product", user(), "name", "Messo da un admin");
        DocumentLine line = new DocumentLine();
        line.setDocument(mine);
        line.setLineNo(1);
        line.setKind(DocumentLine.LineKind.PRODUCT);
        line.setProduct(product);
        line.setDescription("x");
        line.setQuantity(BigDecimal.ONE);
        line.setUnitPrice(BigDecimal.TEN);
        lines.save(line);

        mvc.perform(json(put("/api/records/{id}/lines", mine.getId()),
                        "[{\"kind\":\"PRODUCT\",\"quantity\":2,\"unitPrice\":10,\"discountType\":\"PERCENT\",\"productId\":\"" + product.getId() + "\"}]").with(as(me)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].quantity").value(2));
    }

    @Test
    void timeIsLoggedAndReadOnlyOnReadableRecords() throws Exception {
        User me = user(role(rw("lead", PermScope.OWN), rw("time", PermScope.OWN)));
        User colleague = user(role(rw("lead", PermScope.ALL), rw("time", PermScope.ALL)));
        Record mine = record("lead", me, "name", "Mio");
        Record theirs = record("lead", colleague, "name", "Altrui");
        TimeEntry hers = new TimeEntry();
        hers.setUserId(colleague.getId());
        hers.setRecordId(mine.getId());
        hers.setObjectKey("lead");
        hers.setStartedAt(Instant.now().minusSeconds(3600));
        hers.setEndedAt(Instant.now());
        hers.setMinutes(60);
        timeEntries.save(hers);
        String entry = "{\"recordId\":\"%s\",\"startedAt\":\"2026-01-10T10:00:00Z\",\"minutes\":30}";

        mvc.perform(json(post("/api/time/start"), "{\"recordId\":\"" + theirs.getId() + "\"}").with(as(me))).andExpect(status().isNotFound());
        mvc.perform(json(post("/api/time"), entry.formatted(theirs.getId())).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(get("/api/time").param("recordId", theirs.getId().toString()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(get("/api/time/summary").param("recordId", theirs.getId().toString()).with(as(me))).andExpect(status().isNotFound());

        mvc.perform(json(post("/api/time"), entry.formatted(mine.getId())).with(as(me))).andExpect(status().isOk());
        // con scope OWN sulle ore, il riepilogo conta solo le proprie
        mvc.perform(get("/api/time/summary").param("recordId", mine.getId().toString()).with(as(me)))
                .andExpect(jsonPath("$[*].userId", containsInAnyOrder(me.getId().toString())));
        mvc.perform(get("/api/time/summary").param("recordId", mine.getId().toString()).with(as(colleague)))
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void emptyingTheTrashNeedsWriteOnTheRecord() throws Exception {
        Record trashed = record("lead", user(), "name", "Cestinato");
        trashed.setDeleted(true);
        records.save(trashed);

        mvc.perform(delete("/api/records/lead/trash/{id}", trashed.getId()).with(as(user(role(ro("lead", PermScope.ALL))))))
                .andExpect(status().isForbidden());
        // legge tutto, scrive solo i suoi
        User readsAllWritesOwn = user(role(ro("lead", PermScope.ALL)), role(new Perm("lead", false, true, false, PermScope.OWN)));
        mvc.perform(delete("/api/records/lead/trash/{id}", trashed.getId()).with(as(readsAllWritesOwn))).andExpect(status().isForbidden());
        assertTrue(records.existsById(trashed.getId()));

        mvc.perform(delete("/api/records/lead/trash/{id}", trashed.getId()).with(as(user(role(rw("lead", PermScope.ALL))))))
                .andExpect(status().isNoContent());
        assertFalse(records.existsById(trashed.getId()));
    }

    @Test
    void eInvoicesFollowTheInvoiceScope() throws Exception {
        User me = user(role(rw("invoice", PermScope.OWN)));
        EInvoice mine = eInvoice(record("invoice", me, "number", "F1"));
        EInvoice theirs = eInvoice(record("invoice", user(), "number", "F2"));

        for (String path : list("", "/xml", "/pdf")) {
            mvc.perform(get("/api/e-invoices/" + theirs.getId() + path).with(as(me))).andExpect(status().isNotFound());
        }
        mvc.perform(get("/api/e-invoices/{id}/xml", mine.getId()).with(as(me))).andExpect(status().isOk());
        mvc.perform(get("/api/e-invoices").with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(mine.getId().toString())))
                .andExpect(jsonPath("$[*].id", not(hasItem(theirs.getId().toString()))));

        User readsAllWritesOwn = user(role(ro("invoice", PermScope.ALL)), role(new Perm("invoice", false, true, false, PermScope.OWN)));
        mvc.perform(post("/api/invoices/{id}/e-invoice", theirs.getInvoice().getId()).with(as(readsAllWritesOwn)))
                .andExpect(status().isForbidden());
    }

    private EInvoice eInvoice(Record invoice) {
        EInvoice e = new EInvoice();
        e.setInvoice(invoice);
        e.setXml("<xml/>");
        e.setStatus(EInvoiceStatus.DRAFT);
        e.setFilename("IT" + UUID.randomUUID().toString().substring(0, 8) + "_1.xml");
        return eInvoices.save(e);
    }

    @Test
    void convertingAQuoteNeedsTheQuote() throws Exception {
        User me = user(role(rw("quote", PermScope.OWN), rw("sales_order", PermScope.ALL)));
        Record theirs = record("quote", user(), "number", "2026-4", "subject", "Altrui");
        Record trashed = record("quote", me, "number", "2026-5");
        trashed.setDeleted(true);
        records.save(trashed);
        Record mine = record("quote", me, "number", "2026-6", "subject", "Mio");

        mvc.perform(post("/api/records/quote/{id}/convert-to-order", theirs.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(post("/api/records/quote/{id}/convert-to-order", trashed.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(post("/api/records/quote/{id}/convert-to-order", mine.getId()).with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value(me.getId().toString()));

        // una chiave non diventa proprietaria: l'ordine resta a chi aveva il preventivo
        Record another = record("quote", me, "number", "2026-7");
        String key = apiKey(role(ro("quote", PermScope.ALL), rw("sales_order", PermScope.ALL)));
        mvc.perform(post("/api/records/quote/{id}/convert-to-order", another.getId()).with(withKey(key))).andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value(me.getId().toString()));
        assertEquals(me.getId(), reload(another).getOwnerId());
    }

    // con "solo i propri" un ordine intestato al collega non si potrebbe aprire
    @Test
    void whoConvertsAQuoteCanOpenTheOrder() throws Exception {
        User colleague = user();
        Record quote = record("quote", colleague, "subject", "Sito", "number", "2026-1");
        Record other = record("quote", colleague, "subject", "Negozio", "number", "2026-2");

        User mineOnly = user(role(ro("quote", PermScope.ALL), rw("sales_order", PermScope.OWN)));
        assertEquals(mineOnly.getId(), records.findById(convert(quote, mineOnly)).orElseThrow().getOwnerId());
        User everything = user(role(ro("quote", PermScope.ALL), rw("sales_order", PermScope.ALL)));
        assertEquals(colleague.getId(), records.findById(convert(other, everything)).orElseThrow().getOwnerId());
    }

    @Test
    void aConvertedQuoteLeadsToItsOrderOnlyWhoCanReadIt() throws Exception {
        Record quote = record("quote", user(), "number", "2026-8");
        User sales = user(role(ro("quote", PermScope.ALL), rw("sales_order", PermScope.ALL)));
        mvc.perform(get("/api/records/quote/{id}/order", quote.getId()).with(as(sales))).andExpect(jsonPath("$.converted").value(false));
        UUID order = convert(quote, sales);

        mvc.perform(get("/api/records/quote/{id}/order", quote.getId()).with(as(sales))).andExpect(jsonPath("$.id").value(order.toString()));
        mvc.perform(get("/api/records/quote/{id}/order", quote.getId()).with(as(user(role(ro("quote", PermScope.ALL))))))
                .andExpect(jsonPath("$.converted").value(true)).andExpect(jsonPath("$.id").value(nullValue()));
    }

    private UUID convert(Record quote, User who) throws Exception {
        String order = mvc.perform(post("/api/records/quote/{id}/convert-to-order", quote.getId()).with(csrf()).with(as(who)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(order, "$.id"));
        mvc.perform(get("/api/records/sales_order/{id}", id).with(as(who))).andExpect(status().isOk());
        return id;
    }

    @Test
    void aNewViewSaysWhenItWasCreated() throws Exception {
        User me = user(role(rw("task", PermScope.OWN)));
        mvc.perform(json(post("/api/views"), "{\"objectKey\":\"task\",\"name\":\"v\",\"config\":{}}").with(as(me)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.createdAt").isNotEmpty());
    }
}
