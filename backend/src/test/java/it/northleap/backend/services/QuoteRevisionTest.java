package it.northleap.backend.services;

import it.northleap.backend.AbstractIntegrationTest;
import it.northleap.backend.dtos.UpsertRecordDto;
import it.northleap.backend.entities.DocumentLine;
import it.northleap.backend.entities.Record;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.exceptions.RbacDeniedException;
import it.northleap.backend.repositories.DocumentLineRepository;
import it.northleap.backend.repositories.RecordLinkRepository;
import it.northleap.backend.repositories.RoleRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

        assertEquals("QUOTE_SUPERSEDED", assertThrows(BadRequestException.class, () ->
                records.update(owner, "quote", parent.getId(), dto(Map.of("notes", "x")), null)).getCode());
        assertThrows(BadRequestException.class, () -> acceptance.createLink(owner, parent.getId()));
        assertThrows(NotFoundException.class, () -> acceptance.view(parent.getId(), link[0], link[1]));
        // dal portale il token non serve
        assertThrows(BadRequestException.class, () -> acceptance.accept(parent, null, "10.0.0.1"));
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

        assertThrows(RbacDeniedException.class, () -> revisions.revise(viewer, parent.getId()));
        assertThrows(RbacDeniedException.class, () -> acceptance.createLink(viewer, parent.getId()));
    }

    @Test
    void onlyQuotesHaveRevisions() {
        Actor owner = actor("owner");
        Record company = records.create(owner, "company", dto(Map.of("name", "Rossi srl")), null);

        assertThrows(NotFoundException.class, () -> revisions.revise(owner, company.getId()));
    }
}
