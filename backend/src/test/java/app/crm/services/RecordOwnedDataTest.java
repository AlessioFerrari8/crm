package app.crm.services;

import app.crm.entities.FileObject;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.file.Path;
import app.crm.authz.AbstractAuthzTest;
import app.crm.calendar.EventMapping;
import app.crm.calendar.EventMappingRepository;
import app.crm.entities.Campaign;
import app.crm.entities.CampaignRecipient;
import app.crm.entities.DocumentLine;
import app.crm.entities.EInvoice;
import app.crm.entities.EInvoiceStatus;
import app.crm.entities.NpsResponse;
import app.crm.entities.NpsSurvey;
import app.crm.entities.Record;
import app.crm.entities.RecordLink;
import app.crm.entities.User;
import app.crm.exceptions.ApiException;
import app.crm.portal.PortalUser;
import app.crm.portal.PortalUserRepository;
import app.crm.repositories.CampaignRecipientRepository;
import app.crm.repositories.CampaignRepository;
import app.crm.repositories.DocumentLineRepository;
import app.crm.repositories.EInvoiceRepository;
import app.crm.repositories.NpsResponseRepository;
import app.crm.repositories.NpsSurveyRepository;
import app.crm.repositories.RecordLinkRepository;
import app.crm.security.Actor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecordOwnedDataTest extends AbstractAuthzTest {

    @Autowired private MergeService mergeService;
    @Autowired private RecordPurgeService purgeService;
    @Autowired private CampaignRepository campaigns;
    @Autowired private CampaignRecipientRepository recipients;
    @Autowired private NpsSurveyRepository surveys;
    @Autowired private NpsResponseRepository answers;
    @Autowired private PortalUserRepository portalUsers;
    @Autowired private EventMappingRepository mappings;
    @Autowired private DocumentLineRepository lines;
    @Autowired private EInvoiceRepository eInvoices;
    @Autowired private RecordLinkRepository links;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FileStorageService files;
    @Autowired private TransactionTemplate tx;

    private User owner;
    private Actor me;

    @BeforeEach
    void someone() {
        owner = user(systemRole("owner"));
        me = actor(owner);
    }

    private Record contact(String name) {
        return record("contact", owner, "firstName", name, "type", "private");
    }

    private Record trashed(Record r) {
        r.setDeleted(true);
        return records.save(r);
    }

    private CampaignRecipient recipient(Record contact) {
        Campaign campaign = new Campaign();
        campaign.setName("Natale");
        campaign.setSubject("Auguri");
        campaign.setBodyHtml("<p>x</p>");
        campaign.setBodyText("x");
        campaign.setTrackingSecret("s");
        CampaignRecipient r = new CampaignRecipient();
        r.setCampaign(campaigns.save(campaign));
        r.setRecordId(contact.getId());
        r.setEmail("ada@example.test");
        return recipients.save(r);
    }

    private NpsResponse answer(Record contact, Integer score) {
        NpsSurvey survey = new NpsSurvey();
        survey.setName("Dopo il lavoro");
        NpsResponse r = new NpsResponse();
        r.setSurvey(surveys.save(survey));
        r.setRecordId(contact.getId());
        r.setToken(UUID.randomUUID().toString());
        r.setScore(score);
        r.setComment("Sono Ada");
        r.setSentAt(Instant.now());
        return answers.save(r);
    }

    private EventMapping mapping(Record event) {
        EventMapping m = new EventMapping();
        m.setAccountId(UUID.randomUUID());
        m.setExternalEventId("e1");
        m.setRecordId(event.getId());
        return mappings.save(m);
    }

    private DocumentLine line(Record document, Record product) {
        DocumentLine line = new DocumentLine();
        line.setDocument(document);
        line.setLineNo(1);
        line.setDescription("Vite");
        line.setProduct(product);
        line.setQuantity(BigDecimal.ONE);
        line.setUnitPrice(BigDecimal.TEN);
        line.setVatPercent(BigDecimal.ZERO);
        line.setNetTotal(BigDecimal.TEN);
        line.setVatTotal(BigDecimal.ZERO);
        line.setGrossTotal(BigDecimal.TEN);
        return lines.save(line);
    }

    private EInvoice eInvoice(Record invoice, EInvoiceStatus status) {
        EInvoice e = new EInvoice();
        e.setInvoice(invoice);
        e.setXml("<xml/>");
        e.setStatus(status);
        e.setFilename("IT" + UUID.randomUUID() + ".xml");
        return eInvoices.save(e);
    }

    @Test
    void campaignsAnswersEventsAndLinesFollowTheWinner() {
        Record winner = contact("Ada");
        Record loser = contact("Ada L.");
        CampaignRecipient recipient = recipient(loser);
        NpsResponse answer = answer(loser, 9);
        mergeService.merge(me, winner.getId(), loser.getId(), List.of());
        assertThat(recipients.findById(recipient.getId()).orElseThrow().getRecordId()).isEqualTo(winner.getId());
        assertThat(answers.findById(answer.getId()).orElseThrow().getRecordId()).isEqualTo(winner.getId());

        Record event = record("calendar_event", owner, "title", "A", "start", "2027-01-01T10:00:00Z");
        Record twin = record("calendar_event", owner, "title", "A", "start", "2027-01-01T10:00:00Z");
        EventMapping mapping = mapping(twin);
        mergeService.merge(me, event.getId(), twin.getId(), List.of());
        assertThat(mappings.findById(mapping.getId()).orElseThrow().getRecordId()).isEqualTo(event.getId());

        Record product = record("product", owner, "name", "Vite");
        Record copy = record("product", owner, "name", "Vite 2");
        DocumentLine line = line(record("quote", owner, "number", "O-1", "status", "sent"), copy);
        mergeService.merge(me, product.getId(), copy.getId(), List.of());
        assertThat(jdbc.queryForObject("select product_id from document_line where id = ?", UUID.class, line.getId())).isEqualTo(product.getId());
    }

    // la fattura è bloccata nel contenuto, ma il cliente resta lo stesso: è la sua scheda che ha cambiato id
    @Test
    void anIssuedInvoiceFollowsTheMergedCustomer() {
        Record winner = record("company", owner, "name", "Rossi", "vat", "IT1");
        Record loser = record("company", owner, "name", "Rossi srl", "phone", "0451234567");
        Record invoice = record("invoice", owner, "number", "O-2", "status", "sent", "company", loser.getId().toString(), "issueDate", "boh");
        eInvoice(invoice, EInvoiceStatus.DELIVERED);
        for (Record target : List.of(winner, loser)) {
            RecordLink link = new RecordLink();
            link.setSource(invoice);
            link.setTarget(target);
            link.setRelationKey("invoice.company");
            links.save(link);
        }

        mergeService.merge(me, winner.getId(), loser.getId(), List.of("name", "phone", "inventato"));

        assertThat(reload(invoice).getData()).containsEntry("company", winner.getId().toString()).containsEntry("issueDate", "boh");
        assertThat(links.findBySource_Id(invoice.getId())).singleElement()
                .matches(l -> l.getTarget().getId().equals(winner.getId()));
        assertThat(reload(winner).getData()).containsEntry("vat", "IT1").containsEntry("phone", "0451234567").doesNotContainKey("inventato");
        assertThat(reload(winner).getTitle()).isEqualTo("Rossi srl");
        assertThat(reload(loser).isDeleted()).isTrue();
    }

    @Test
    void aUniqueValueCanBeTakenFromTheLoser() {
        UUID company = objectTypes.findByKey("company").orElseThrow().getId();
        String unique = "update field_def set is_unique = ? where object_type_id = ? and key = 'vat'";
        assertThat(jdbc.update(unique, true, company)).isEqualTo(1);
        try {
            String number = "IT" + UUID.randomUUID();
            Record winner = record("company", owner, "name", "Bianchi");
            Record loser = record("company", owner, "name", "Bianchi srl", "vat", number);
            mergeService.merge(me, winner.getId(), loser.getId(), List.of("vat"));
            assertThat(reload(winner).getData()).containsEntry("vat", number);
        } finally {
            jdbc.update(unique, false, company);
        }
    }

    // GDPR: via chi era, dentro quello che serve alle statistiche
    @Test
    void purgingAContactForgetsThePersonAndKeepsTheNumbers() {
        Record contact = trashed(contact("Ada"));
        CampaignRecipient recipient = recipient(contact);
        NpsResponse answered = answer(contact, 9);
        NpsResponse waiting = answer(contact, null);
        PortalUser customer = new PortalUser();
        customer.setEmail(UUID.randomUUID() + "@example.test");
        customer.setContactRecordId(contact.getId());
        portalUsers.save(customer);
        EventMapping mapping = mapping(contact);

        purgeService.purge(me, "contact", contact.getId(), null);

        assertThat(records.findById(contact.getId())).isEmpty();
        assertThat(recipients.findById(recipient.getId()).orElseThrow()).matches(r -> r.getEmail() == null && r.getRecordId() == null);
        assertThat(answers.findById(answered.getId()).orElseThrow())
                .matches(a -> a.getScore() == 9 && a.getComment() == null && !contact.getId().equals(a.getRecordId()));
        assertThat(answers.findById(waiting.getId())).isEmpty();
        assertThat(portalUsers.findById(customer.getId())).isEmpty();
        assertThat(mappings.findById(mapping.getId())).isEmpty();
    }

    @Test
    void whatTheLawOrADocumentNeedsIsNotPurged() {
        Record invoice = trashed(record("invoice", owner, "number", "O-3"));
        eInvoice(invoice, EInvoiceStatus.SENT);
        refused("INVOICE_HAS_EINVOICE", "invoice", invoice);

        Record product = trashed(record("product", owner, "name", "Vite"));
        Record quote = record("quote", owner, "number", "O-4", "status", "draft");
        line(quote, product);
        refused("RECORD_IN_DOCUMENTS", "product", product);

        purgeService.purge(me, "quote", trashed(quote).getId(), null);
        purgeService.purge(me, "product", product.getId(), null);
        assertThat(records.findById(product.getId())).isEmpty();
    }

    private void refused(String code, String type, Record r) {
        assertThatThrownBy(() -> purgeService.purge(me, type, r.getId(), null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo(code));
        assertThat(records.findById(r.getId())).isPresent();
    }

    // un'eliminazione annullata rimette le righe: i file devono esserci ancora
    @Test
    void filesLeaveTheDiskOnlyWhenThePurgeIsCommitted() {
        Record doc = trashed(contact("Con allegato"));
        FileObject stored = files.store(new MockMultipartFile("file", "nota.txt", "text/plain", "ciao".getBytes()),
                owner.getId(), doc.getId(), false);
        Path onDisk = files.resolveOnDisk(stored);

        tx.executeWithoutResult(status -> {
            purgeService.purge(me, "contact", doc.getId(), null);
            status.setRollbackOnly();
        });
        assertThat(onDisk).exists();

        purgeService.purge(me, "contact", doc.getId(), null);
        assertThat(onDisk).doesNotExist();
    }
}
