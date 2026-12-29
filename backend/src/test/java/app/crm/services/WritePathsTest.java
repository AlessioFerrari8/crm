package app.crm.services;

import app.crm.authz.AbstractAuthzTest;
import app.crm.dtos.PublicFormSubmission;
import app.crm.entities.AuditLog;
import app.crm.entities.EInvoice;
import app.crm.entities.EInvoiceStatus;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.events.RecordCreatedEvent;
import app.crm.events.RecordUpdatedEvent;
import app.crm.exceptions.RecordValidationException;
import app.crm.portal.PortalPrincipal;
import app.crm.portal.PortalService;
import app.crm.repositories.AuditLogRepository;
import app.crm.repositories.EInvoiceRepository;
import app.crm.security.Actor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// chi scrive record senza passare da una scheda: automazioni, modulo pubblico, portale, preventivi
@RecordApplicationEvents
class WritePathsTest extends AbstractAuthzTest {

    @Autowired private WorkflowActionExecutor executor;
    @Autowired private PublicFormService forms;
    @Autowired private PortalService portal;
    @Autowired private QuoteAcceptService acceptance;
    @Autowired private QuoteRevisionService revisions;
    @Autowired private DocumentConversionService conversion;
    @Autowired private AuditLogRepository audit;
    @Autowired private EInvoiceRepository eInvoices;
    @Autowired private TransactionTemplate tx;
    @Autowired private ApplicationEvents published;

    private User owner;
    private User colleague;

    @BeforeEach
    void people() {
        owner = user(systemRole("owner"));
        colleague = user(systemRole("owner"));
    }

    private Map<String, Object> execute(Map<String, Object> action, Record source) {
        return executor.execute(action, source, WorkflowExecution.of(workflow(), source.getId(), WorkflowChain.from(WriteOrigin.USER)));
    }

    private Record created(Map<String, Object> action, Record source) {
        return records.findById((UUID) execute(action, source).get("created")).orElseThrow();
    }

    private List<AuditLog> audit(String type, Record r) {
        return audit.findTop100ByResourceAndResourceIdOrderByCreatedAtDesc(type, r.getId().toString());
    }

    @Test
    void whatAnAutomationCreatesBelongsToTheOwnerOfTheSource() {
        Record invoice = record("invoice", owner, "number", "W-1", "status", "draft", "dueDate", "2027-03-10");
        List<Record> born = List.of(
                created(Map.of("type", "create_reminder", "title", "Verifica {{record.number}}", "dueField", "dueDate", "_objectKey", "invoice"), invoice),
                created(Map.of("type", "create_task", "title", "Chiama", "delayHours", 1), invoice),
                created(Map.of("type", "create_calendar_event", "title", "Scadenza", "startField", "dueDate"), invoice),
                created(Map.of("type", "create_record", "objectKey", "project", "map", Map.of("name", "P {{record.number}}")), invoice));

        List<String> types = List.of("reminder", "task", "calendar_event", "project");
        for (int i = 0; i < born.size(); i++) {
            assertThat(born.get(i).getOwnerId()).isEqualTo(owner.getId());
            assertThat(audit(types.get(i), born.get(i))).singleElement().satisfies(a -> {
                assertThat(a.getAction()).isEqualTo("create");
                assertThat(a.getActorType()).isEqualTo("system");
            });
        }
        assertThat(born.getFirst().getData()).containsEntry("title", "Verifica W-1").containsEntry("done", false)
                .containsEntry("sourceId", invoice.getId().toString()).containsEntry("sourceObject", "invoice");
        assertThat(born.get(1).getStatus()).isEqualTo("todo");
        assertThat(published.stream(RecordCreatedEvent.class)).hasSize(4)
                .allMatch(e -> e.workflows() && e.origin() == WriteOrigin.WORKFLOW && e.chain().depth() == 1);
    }

    @Test
    void anAutomationCannotWriteWhatAPersonCouldNot() {
        Record deal = record("opportunity", owner, "name", "Tetto", "stage", "prospect");

        assertThatThrownBy(() -> execute(Map.of("type", "update_record", "set", Map.of("stage", "inventato")), deal))
                .isInstanceOf(RecordValidationException.class);
        assertThatThrownBy(() -> execute(Map.of("type", "create_record", "objectKey", "project", "map", Map.of("status", "planned")), deal))
                .isInstanceOf(RecordValidationException.class);
        assertThat(reload(deal).getData()).containsEntry("stage", "prospect");
    }

    @Test
    void theDailyAutomationStillMarksATransmittedInvoiceAsOverdue() {
        Record invoice = record("invoice", owner, "number", "W-2", "status", "sent", "total", 100);
        EInvoice e = new EInvoice();
        e.setInvoice(invoice);
        e.setXml("<xml/>");
        e.setStatus(EInvoiceStatus.DELIVERED);
        e.setFilename("IT" + UUID.randomUUID() + ".xml");
        eInvoices.save(e);

        execute(Map.of("type", "update_record", "set", Map.of("status", "overdue")), invoice);

        assertThat(reload(invoice).getStatus()).isEqualTo("overdue");
        assertThat(invoice.getStatus()).isEqualTo("overdue");
    }

    @Test
    void aPublicFormLeavesAHistoryAndStartsTheAutomations() {
        ObjectType lead = objectTypes.findByKey("lead").orElseThrow();
        lead.setPublicForm(true);
        objectTypes.save(lead);
        try {
            PublicFormSubmission sent = new PublicFormSubmission();
            sent.setData(Map.of("name", "Dal sito", "id", "x"));
            forms.submit("lead", sent);
        } finally {
            lead.setPublicForm(false);
            objectTypes.save(lead);
        }

        RecordCreatedEvent event = published.stream(RecordCreatedEvent.class).findFirst().orElseThrow();
        assertThat(event.origin()).isEqualTo(WriteOrigin.FORM);
        assertThat(event.workflows()).isTrue();
        Record r = reload(event.record());
        assertThat(r.getTitle()).isEqualTo("Dal sito");
        assertThat(r.getOwnerId()).isNull();
        assertThat(r.getData()).doesNotContainKey("id");
        assertThat(audit("lead", r)).singleElement().matches(a -> "create".equals(a.getAction()));
    }

    @Test
    void aTicketFromThePortalGoesToWhoFollowsTheContactAndReopensWithAHistory() {
        Record contact = record("contact", owner, "firstName", "Ada", "type", "private");
        PortalPrincipal customer = new PortalPrincipal(UUID.randomUUID(), contact.getId(), "ada@example.test");

        Record ticket = records.findById(portal.openTicket(customer, " Non parte ", null, "10.0.0.1").id()).orElseThrow();
        assertThat(ticket.getOwnerId()).isEqualTo(owner.getId());
        assertThat(ticket.getTitle()).isEqualTo("Non parte");
        assertThat(ticket.getStatus()).isEqualTo("open");
        assertThat(ticket.getData().get("number")).asString().startsWith("TT");
        assertThat(audit("ticket", ticket)).singleElement().matches(a -> customer.portalUserId().equals(a.getActorId()));

        Record waiting = record("ticket", owner, "subject", "Fermo", "status", "pending", "contact", contact.getId().toString());
        portal.reply(customer, waiting.getId(), "Ancora fermo");
        assertThat(reload(waiting).getStatus()).isEqualTo("open");
        assertThat(audit("ticket", waiting)).singleElement().matches(a -> "update".equals(a.getAction()));
    }

    // un'opzione tolta dopo, un importo importato male: il cliente non può farci niente
    @Test
    void anOldInvalidValueDoesNotStopACustomerFromAccepting() {
        Record quote = record("quote", owner, "number", "W-3", "status", "sent", "quoteDate", "boh", "campoTolto", "resta");
        quote.setTitle("Tetto di casa");
        records.save(quote);

        tx.executeWithoutResult(s -> acceptance.accept(Actor.SYSTEM, reload(quote), "ok", "10.0.0.1"));

        Record accepted = reload(quote);
        assertThat(accepted.getStatus()).isEqualTo("accepted");
        assertThat(accepted.getData()).containsEntry("status", "accepted").containsEntry("acceptNote", "ok")
                .containsEntry("quoteDate", "boh").containsEntry("campoTolto", "resta").containsKey("acceptedAt");
        assertThat(accepted.getTitle()).isEqualTo("Tetto di casa");
        assertThat(audit("quote", quote)).singleElement().matches(a -> "10.0.0.1".equals(a.getIp()));
        assertThat(published.stream(RecordUpdatedEvent.class)).singleElement()
                .matches(e -> e.workflows() && e.origin() == WriteOrigin.PORTAL && "sent".equals(e.beforeStatus()));
    }

    @Test
    void orderAndRevisionStayWithWhoFollowsTheQuote() {
        Record contact = record("contact", owner, "firstName", "Ada", "type", "private");
        Record quote = record("quote", owner, "number", "W-4", "status", "sent", "subject", "Tetto", "company", "Rossi srl", "contact", contact.getId().toString());
        contact.setDeleted(true);
        records.save(contact);

        Record order = reload(conversion.quoteToOrder(actor(colleague), quote.getId()));
        assertThat(order.getOwnerId()).isEqualTo(owner.getId());
        assertThat(order.getTitle()).isEqualTo("Tetto");
        assertThat(order.getStatus()).isEqualTo("created");
        // un contatto nel cestino non si collega, ma non ferma la conversione
        assertThat(order.getData()).doesNotContainKeys("contact", "company").containsEntry("quote", quote.getId().toString());
        assertThat(audit("sales_order", order)).extracting(AuditLog::getAction).contains("create");
        assertThat(audit("sales_order", order)).allMatch(a -> colleague.getId().equals(a.getActorId()));

        Record other = record("quote", owner, "number", "W-5", "status", "sent");
        assertThat(revisions.revise(actor(colleague), other.getId()).getOwnerId()).isEqualTo(owner.getId());
        assertThat(audit("quote", other)).singleElement().matches(a -> "update".equals(a.getAction()));
        assertThat(reload(other).getStatus()).isEqualTo("superseded");
    }

    private static app.crm.entities.Workflow workflow() {
        app.crm.entities.Workflow wf = new app.crm.entities.Workflow();
        wf.setId(java.util.UUID.randomUUID());
        return wf;
    }

    @Test
    void aSecondConversionIsRefusedInTheUsersLanguage() {
        Record quote = record("quote", owner, "number", "W-9", "status", "sent");
        conversion.quoteToOrder(actor(owner), quote.getId());

        assertThatThrownBy(() -> conversion.quoteToOrder(actor(owner), quote.getId()))
                .isInstanceOf(app.crm.exceptions.ApiException.class).hasMessage("QUOTE_ALREADY_CONVERTED");
    }
}
