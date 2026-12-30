package app.crm.services;

import app.crm.AbstractIntegrationTest;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.DocumentLine;
import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.BadRequestException;
import app.crm.exceptions.NotFoundException;
import app.crm.exceptions.ApiException;
import app.crm.i18n.Messages;
import app.crm.repositories.DocumentLineRepository;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordLinkRepository;
import app.crm.repositories.RecordRepository;
import app.crm.repositories.RoleRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional
class QuoteRevisionTest extends AbstractIntegrationTest {

    @Autowired private QuoteRevisionService revisions;
    @Autowired private QuoteAcceptService acceptance;
    @Autowired private RecordsService records;
    @Autowired private DocumentLineRepository lines;
    @Autowired private RecordLinkRepository links;
    @Autowired private RoleRepository roles;
    @Autowired private RecordRepository repository;
    @Autowired private ObjectTypeRepository types;
    @Autowired private DocumentConversionService conversion;
    @Autowired private DocumentLineService documentLines;
    @Autowired private Messages messages;

    private Actor actor(String role) {
        return new Actor(UUID.randomUUID(), ActorType.USER, role + "@example.com",
                List.of(roles.findByKey(role).orElseThrow().getId()));
    }

    private Record quote(Actor actor, String number) {
        Record quote = records.create(actor, "quote", dto(Map.of("number", number, "status", "draft")), null);
        DocumentLine line = new DocumentLine();
        line.setDocument(quote);
        line.setLineNo(1);
        line.setDescription("Posa in opera");
        line.setQuantity(new BigDecimal("2"));
        line.setUnitPrice(new BigDecimal("50"));
        line.setVatPercent(new BigDecimal("22"));
        line.setNetTotal(new BigDecimal("100"));
        line.setVatTotal(new BigDecimal("22"));
        line.setGrossTotal(new BigDecimal("122"));
        lines.save(line);
        return quote;
    }

    private static UpsertRecordDto dto(Map<String, Object> data) {
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(data);
        return dto;
    }

    // [token, firma] del link mandato al cliente
    private static String[] signature(String link) {
        return Stream.of(URI.create(link).getQuery().split("&")).map(p -> p.substring(2)).toArray(String[]::new);
    }

    @Test
    void revisionOfAnAcceptedQuoteIsACleanEditableDraft() {
        Actor owner = actor("owner");
        Record parent = quote(owner, "T-1");
        String[] link = signature(acceptance.createLink(owner, parent.getId()));
        acceptance.accept(parent.getId(), link[0], link[1], "va bene", "10.0.0.1");
        assertEquals("accepted", parent.getStatus());
        assertEquals("accepted", parent.getData().get("status"));

        Record revision = revisions.revise(owner, parent.getId());

        assertEquals("draft", revision.getStatus());
        assertEquals("draft", revision.getData().get("status"));
        assertEquals("T-1_2", revision.getData().get("number"));
        assertTrue(revision.getData().keySet().stream().noneMatch(k -> k.startsWith("accept") || k.equals("sentAt")));
        assertEquals(1, lines.findByDocumentIdOrderByLineNo(revision.getId()).size());
        // il collegamento al padre si vede dalla sua scheda
        assertEquals(1, links.findByTarget_IdAndSource_IsDeletedFalse(parent.getId()).size());
        records.update(owner, "quote", revision.getId(), dto(Map.of("notes", "sconto rivisto")), null);
        assertEquals("draft", revision.getStatus());

        assertEquals("superseded", parent.getStatus());
        assertEquals("superseded", parent.getData().get("status"));
    }

    @Test
    void theReplacedQuoteIsLockedAndItsLinkIsDead() {
        Actor owner = actor("owner");
        Record parent = quote(owner, "T-2");
        String[] link = signature(acceptance.createLink(owner, parent.getId()));
        assertEquals("sent", parent.getData().get("status"));

        revisions.revise(owner, parent.getId());

        assertEquals("QUOTE_SUPERSEDED", assertThrows(ApiException.class, () ->
                records.update(owner, "quote", parent.getId(), dto(Map.of("subject", "x")), null)).getCode());
        assertThrows(ApiException.class, () -> acceptance.createLink(owner, parent.getId()));
        assertThrows(NotFoundException.class, () -> acceptance.view(parent.getId(), link[0], link[1]));
        // dal portale il token non serve
        assertThrows(BadRequestException.class, () -> acceptance.accept(Actor.SYSTEM, parent, null, "10.0.0.1"));
        assertFalse(parent.getData().containsKey("acceptedAt"));
    }

    @Test
    void numbersAreNotReusedAfterARevisionIsDeleted() {
        Actor owner = actor("owner");
        Record parent = quote(owner, "T-3");
        Record first = revisions.revise(owner, parent.getId());
        records.remove(owner, "quote", first.getId(), null);

        assertEquals("T-3_3", revisions.revise(owner, parent.getId()).getData().get("number"));
    }

    @Test
    void whoCanOnlyReadCannotReviseOrSend() {
        Record parent = quote(actor("owner"), "T-4");
        Actor viewer = actor("viewer");

        assertThrows(ApiException.class, () -> revisions.revise(viewer, parent.getId()));
        assertThrows(ApiException.class, () -> acceptance.createLink(viewer, parent.getId()));
    }

    @Test
    void onlyQuotesHaveRevisions() {
        Actor owner = actor("owner");
        Record company = records.create(owner, "company", dto(Map.of("name", "Rossi srl")), null);

        assertThrows(NotFoundException.class, () -> revisions.revise(owner, company.getId()));
    }

    // come lo lascia un'importazione: niente righe, i totali scritti a mano
    private Record stored(String type, Map<String, Object> data) {
        Record r = new Record();
        r.setObjectType(types.findByKey(type).orElseThrow());
        r.setTitle(type);
        r.setStatus((String) data.get("status"));
        r.setData(new HashMap<>(data));
        return repository.saveAndFlush(r);
    }

    @Test
    void aQuoteWithoutLinesKeepsItsTotalsInTheRevision() {
        Record parent = stored("quote", Map.of("number", "T-5", "status", "sent", "total", 1220.0, "vatTotal", 220.0));

        Map<String, Object> data = revisions.revise(actor("owner"), parent.getId()).getData();

        assertEquals(0, new BigDecimal("1220").compareTo(new BigDecimal(data.get("total").toString())));
        assertEquals(0, new BigDecimal("220").compareTo(new BigDecimal(data.get("vatTotal").toString())));
    }

    // il numero è testo libero: una parentesi o un punto non sono un'espressione regolare
    @Test
    void theQuoteNumberIsNotAPattern() {
        Actor owner = actor("owner");
        stored("quote", Map.of("number", "TX6_9", "status", "draft"));

        assertEquals("T.6_2", revisions.revise(owner, quote(owner, "T.6").getId()).getData().get("number"));
        assertEquals("T(7_2", revisions.revise(owner, quote(owner, "T(7").getId()).getData().get("number"));
    }

    @Test
    void onlyASentQuoteIsAccepted() {
        for (String status : List.of("draft", "rejected", "superseded")) {
            Record q = stored("quote", Map.of("number", "T-8", "status", status));
            assertThrows(BadRequestException.class, () -> acceptance.accept(Actor.SYSTEM, q, null, "10.0.0.1"));
            assertEquals(status, q.getStatus());
        }
    }

    @Test
    void acceptingKeepsWhatIsAlreadyThere() {
        Record q = stored("quote", Map.of("number", "T-9", "status", "sent", "notes", "posa inclusa", "total", 10.0));

        acceptance.accept(Actor.SYSTEM, q, "ok", "10.0.0.1");

        assertEquals("accepted", q.getData().get("status"));
        assertEquals("posa inclusa", q.getData().get("notes"));
        assertEquals(10.0, q.getData().get("total"));
    }

    // dati importati: una scadenza che non è una data vale come nessuna scadenza
    @Test
    void anUnreadableExpiryIsNoExpiry() {
        Actor owner = actor("owner");
        for (String validUntil : List.of("30 giorni", "2020", "", "fine del mese prossimo")) {
            Record q = stored("quote", Map.of("number", "T-10", "status", "sent", "validUntil", validUntil));
            String[] link = signature(acceptance.createLink(owner, q.getId()));
            assertNull(acceptance.view(q.getId(), link[0], link[1]).validUntil());
            acceptance.accept(q.getId(), link[0], link[1], null, "10.0.0.1");
            assertEquals("accepted", q.getStatus());
        }
        Record expired = stored("quote", Map.of("number", "T-11", "status", "sent", "validUntil", "2020-01-31"));
        assertThrows(BadRequestException.class, () -> acceptance.accept(Actor.SYSTEM, expired, null, "10.0.0.1"));
    }

    // un rifiuto si supera mandando di nuovo il preventivo: il link nuovo deve funzionare
    @Test
    void aRejectedQuoteSentAgainCanBeAccepted() {
        Record q = stored("quote", Map.of("number", "T-12", "status", "rejected"));
        String[] link = signature(acceptance.createLink(actor("owner"), q.getId()));

        acceptance.accept(q.getId(), link[0], link[1], null, "10.0.0.1");

        assertEquals("accepted", q.getStatus());
    }

    @Test
    void theOrderCarriesTheContactAndASupersededQuoteHasNone() {
        Actor owner = actor("owner");
        Record contact = stored("contact", Map.of("firstName", "Ada", "type", "private"));
        Record q = stored("quote", Map.of("number", "T-13", "status", "sent", "contact", contact.getId().toString()));

        Record order = conversion.quoteToOrder(owner, q.getId());
        assertEquals(contact.getId().toString(), order.getData().get("contact"));
        assertEquals("created", order.getStatus());
        assertEquals("created", order.getData().get("status"));

        Record old = stored("quote", Map.of("number", "T-14", "status", "superseded"));
        assertEquals("QUOTE_SUPERSEDED", assertThrows(BadRequestException.class, () ->
                conversion.quoteToOrder(owner, old.getId())).getCode());
    }

    @Test
    void convertingAnAlreadyConvertedQuoteIsRefusedWithATranslatedCode() {
        Actor owner = actor("owner");
        Record q = stored("quote", Map.of("number", "T-18", "status", "sent"));
        conversion.quoteToOrder(owner, q.getId());

        ApiException error = assertThrows(ApiException.class, () -> conversion.quoteToOrder(owner, q.getId()));
        assertEquals("QUOTE_ALREADY_CONVERTED", error.getCode());
        assertEquals("Questo preventivo è già stato convertito in un ordine.", messages.text(error.getCode(), error.getParams(), "it"));
        assertEquals("This quote has already been converted to an order.", messages.text(error.getCode(), error.getParams(), "en"));
    }

    // amount è il vecchio importo a mano, nascosto ma ancora letto da report e workflow
    @Test
    void theLegacyInvoiceAmountFollowsTheTotal() {
        Record source = quote(actor("owner"), "T-15");
        Record invoice = stored("invoice", Map.of("number", "F-1", "status", "draft", "amount", 5.0));

        documentLines.copyLines(actor("owner"), source.getId(), invoice.getId());

        assertEquals(new BigDecimal("122.00"), invoice.getData().get("total"));
        assertEquals(invoice.getData().get("total"), invoice.getData().get("amount"));
        assertFalse(source.getData().containsKey("amount"));
    }
}
