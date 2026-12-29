package app.crm.services;

import app.crm.i18n.Messages;
import app.crm.modules.AllModulesOn;
import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordLinkRepository;
import app.crm.repositories.RecordRepository;
import org.junit.jupiter.api.BeforeEach;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkflowActionExecutorTest {

    @Mock
    private ObjectTypeRepository objectTypeRepository;
    @Mock
    private RecordRepository recordRepository;
    @Mock
    private RecordLinkRepository recordLinkRepository;
    @Mock
    private EmailService emailService;
    @Mock
    private NotificationService notificationService;

    @Mock
    private NpsService npsService;
    @Mock
    private SafeHttpClient safeHttpClient;

    private WorkflowActionExecutor executor;
    private boolean gateOpen = true;

    @BeforeEach
    void setUp() {
        // simula la generazione UUID in-memory di Hibernate (GenerationType.UUID, popolata
        // subito al save senza bisogno di round-trip col DB) - il mock di RecordRepository non
        // lo fa da solo
        lenient().when(recordRepository.save(any(Record.class))).thenAnswer(inv -> {
            Record r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(UUID.randomUUID());
            }
            return r;
        });
        executor = executorWith(safeHttpClient);
    }

    private WorkflowActionExecutor executorWith(SafeHttpClient http) {
        return new WorkflowActionExecutor(
                objectTypeRepository, recordRepository, recordLinkRepository,
                writer(), new ConditionEvaluator(), http, JsonMapper.builder().build(),
                emailService, notificationService, npsService, () -> gateOpen, AllModulesOn.service(), mock(Messages.class));
    }

    private Map<String, Object> execute(Map<String, Object> action, Record source) {
        return execute(executor, action, source);
    }

    private static Map<String, Object> execute(WorkflowActionExecutor executor, Map<String, Object> action, Record source) {
        return executor.execute(action, source, WorkflowExecution.of(workflow(), null, WorkflowChain.from(WriteOrigin.USER)));
    }

    // quello vero, con attorno il minimo: le azioni devono passare dalla validazione
    @SuppressWarnings("unchecked")
    private RecordWriter writer() {
        ObjectProvider<RecordHook> hooks = mock(ObjectProvider.class);
        lenient().when(hooks.orderedStream()).thenAnswer(inv -> Stream.empty());
        return new RecordWriter(mock(EntityManager.class), recordRepository, recordLinkRepository, new RecordValidator(AllModulesOn.service()), mock(RecordQueryService.class),
                mock(AuditService.class), mock(ApplicationEventPublisher.class), mock(DocumentNumberService.class),
                new DocumentLockGuard(List.of()), mock(RecordAccessService.class), hooks);
    }

    private ObjectType seeded(String key) {
        return switch (key) {
            case "reminder" -> objectType(key, field("title", FieldType.TEXT), field("dueAt", FieldType.DATETIME),
                    field("done", FieldType.BOOLEAN), field("sourceId", FieldType.TEXT));
            case "task" -> objectType(key, field("title", FieldType.TEXT), field("status", FieldType.STATUS),
                    field("dueDate", FieldType.DATETIME));
            default -> objectType(key, field("title", FieldType.TEXT), field("start", FieldType.DATETIME),
                    field("end", FieldType.DATETIME));
        };
    }

    private Record stored(Record r) {
        when(recordRepository.findById(r.getId())).thenReturn(Optional.of(r));
        return r;
    }

    private ObjectType objectType(String key, FieldDef... fields) {
        ObjectType obj = new ObjectType();
        obj.setId(UUID.randomUUID());
        obj.setKey(key);
        obj.setFields(List.of(fields));
        return obj;
    }

    private FieldDef field(String key, FieldType type) {
        FieldDef f = new FieldDef();
        f.setKey(key);
        f.setType(type);
        return f;
    }

    private Record record(Map<String, Object> data) {
        Record r = new Record();
        r.setId(UUID.randomUUID());
        r.setObjectType(objectType("project"));
        r.setData(data);
        lenient().when(recordRepository.findById(r.getId())).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void updateRecordSkipsWhenRecordNull() {
        Map<String, Object> result = execute(Map.of("type", "update_record", "set", Map.of("stage", "won")), null);
        assertTrue(result.containsKey("skipped"));
    }

    @Test
    void updateRecordMergesDataAndStatusColumn() {
        Record r = record(new java.util.LinkedHashMap<>(Map.of("stage", "prospect")));
        r.setObjectType(objectType("deal", field("stage", FieldType.TEXT), field("status", FieldType.STATUS)));
        Map<String, Object> action = Map.of("type", "update_record", "set", Map.of("status", "won"));
        execute(action, stored(r));
        verify(recordRepository).save(r);
        assertEquals("won", r.getStatus());
        assertEquals("won", r.getData().get("status"));
        assertEquals("prospect", r.getData().get("stage"));
    }

    @Test
    void createRecordInterpolatesMapAndDerivesTitleStatus() {
        FieldDef nameField = field("name", FieldType.TEXT);
        ObjectType opp = objectType("opportunity", nameField);
        when(objectTypeRepository.findByKey("opportunity")).thenReturn(Optional.of(opp));
        Record source = record(Map.of("name", "Acme"));

        Map<String, Object> action = Map.of("type", "create_record", "objectKey", "opportunity",
                "map", Map.of("name", "Opp. da {{record.name}}"));
        Map<String, Object> result = execute(action, source);

        assertNotNull(result.get("created"));
        verify(recordRepository).save(any(Record.class));
    }

    @Test
    void anInvoiceBornFromAnAmountHasATotal() {
        ObjectType invoice = objectType("invoice", field("amount", FieldType.CURRENCY), field("total", FieldType.CURRENCY));
        when(objectTypeRepository.findByKey("invoice")).thenReturn(Optional.of(invoice));

        execute(Map.of("type", "create_record", "objectKey", "invoice", "map", Map.of("amount", "{{record.amount}}")),
                record(Map.of("amount", 5000)));

        verify(recordRepository).save(org.mockito.ArgumentMatchers.<Record>argThat(r -> new BigDecimal("5000.00").equals(r.getData().get("total"))));
    }

    @Test
    void createRecordReturnsErrorForUnknownObjectKey() {
        when(objectTypeRepository.findByKey("nope")).thenReturn(Optional.empty());
        Map<String, Object> result = execute(Map.of("type", "create_record", "objectKey", "nope", "map", Map.of()), null);
        assertEquals("object inesistente", result.get("error"));
    }

    @Test
    void createLinkSkipsWhenNoTargetId() {
        Map<String, Object> result = execute(Map.of("type", "create_link"), record(Map.of()));
        assertTrue(result.containsKey("skipped"));
    }

    @Test
    void createLinkCreatesRecordLink() {
        UUID targetId = UUID.randomUUID();
        Record target = record(Map.of());
        when(recordRepository.getReferenceById(targetId)).thenReturn(target);
        Map<String, Object> action = Map.of("type", "create_link", "_targetId", targetId.toString(), "relationKey", "contact.company");
        Map<String, Object> result = execute(action, record(Map.of()));
        assertEquals(true, result.get("linked"));
        verify(recordLinkRepository).save(any());
    }

    @Test
    void createReminderUsesDueFieldWithOffsetDays() {
        ObjectType reminderType = seeded("reminder");
        when(objectTypeRepository.findByKey("reminder")).thenReturn(Optional.of(reminderType));
        Instant deadline = Instant.now().plus(10, ChronoUnit.DAYS);
        Record source = record(Map.of("deadline", deadline.toString()));

        Map<String, Object> action = Map.of("type", "create_reminder", "title", "Scadenza {{record.deadline}}",
                "dueField", "deadline", "offsetDays", 3, "_objectKey", "project");
        execute(action, source);

        org.mockito.ArgumentCaptor<Record> captor = org.mockito.ArgumentCaptor.forClass(Record.class);
        verify(recordRepository).save(captor.capture());
        Map<String, Object> data = captor.getValue().getData();
        Instant dueAt = Instant.parse((String) data.get("dueAt"));
        assertTrue(dueAt.isBefore(deadline));
        assertEquals(false, data.get("done"));
    }

    @Test
    void createTaskFallsBackToDelayHoursWhenNoDueField() {
        ObjectType taskType = seeded("task");
        when(objectTypeRepository.findByKey("task")).thenReturn(Optional.of(taskType));
        Record source = record(Map.of());

        Map<String, Object> action = Map.of("type", "create_task", "title", "Analisi", "delayHours", 48);
        execute(action, source);

        org.mockito.ArgumentCaptor<Record> captor = org.mockito.ArgumentCaptor.forClass(Record.class);
        verify(recordRepository).save(captor.capture());
        assertEquals("todo", captor.getValue().getStatus());
        Instant dueDate = Instant.parse((String) captor.getValue().getData().get("dueDate"));
        assertTrue(dueDate.isAfter(Instant.now().plus(47, ChronoUnit.HOURS)));
    }

    @Test
    void createCalendarEventComputesStartAndEnd() {
        ObjectType calType = seeded("calendar_event");
        when(objectTypeRepository.findByKey("calendar_event")).thenReturn(Optional.of(calType));
        Instant due = Instant.now().plus(2, ChronoUnit.DAYS);
        Record source = record(Map.of("dueDate", due.toString()));

        Map<String, Object> action = Map.of("type", "create_calendar_event", "title", "Evento", "startField", "dueDate");
        execute(action, source);

        org.mockito.ArgumentCaptor<Record> captor = org.mockito.ArgumentCaptor.forClass(Record.class);
        verify(recordRepository).save(captor.capture());
        Map<String, Object> data = captor.getValue().getData();
        Instant start = Instant.parse((String) data.get("start"));
        Instant end = Instant.parse((String) data.get("end"));
        assertEquals(due, start);
        assertEquals(start.plus(1, ChronoUnit.HOURS), end);
    }

    // RecordValidator salva i campi DATE come "yyyy-MM-dd": Instant.parse li rifiutava, e l'eccezione annullava anche
    // il salvataggio del record che aveva fatto partire il workflow
    @Test
    void createReminderAcceptsADateOnlyField() {
        when(objectTypeRepository.findByKey("reminder")).thenReturn(Optional.of(seeded("reminder")));
        Map<String, Object> action = Map.of("type", "create_reminder", "title", "Rinnovo", "dueField", "endDate", "offsetDays", 7);

        execute(action, record(Map.of("endDate", "2027-03-10")));

        assertEquals("2027-03-02T23:00:00Z", savedRecord().getData().get("dueAt"));
    }

    @Test
    void createCalendarEventAcceptsADateOnlyField() {
        when(objectTypeRepository.findByKey("calendar_event")).thenReturn(Optional.of(seeded("calendar_event")));
        Map<String, Object> action = Map.of("type", "create_calendar_event", "title", "Evento", "startField", "dueDate");

        execute(action, record(Map.of("dueDate", "2027-03-10")));

        assertEquals("2027-03-09T23:00:00Z", savedRecord().getData().get("start"));
    }

    @Test
    void unreadableDateSkipsTheActionInsteadOfFailing() {
        lenient().when(objectTypeRepository.findByKey(anyString())).thenAnswer(inv -> Optional.of(seeded(inv.getArgument(0))));
        Record source = record(Map.of("dueDate", "domani"));

        Map<String, Object> reminder = execute(Map.of("type", "create_reminder", "dueField", "dueDate"), source);
        Map<String, Object> event = execute(Map.of("type", "create_calendar_event", "startField", "dueDate"), source);

        assertTrue(reminder.containsKey("skipped"));
        assertTrue(event.containsKey("skipped"));
        verify(recordRepository, never()).save(any(Record.class));
    }

    private Record savedRecord() {
        org.mockito.ArgumentCaptor<Record> captor = org.mockito.ArgumentCaptor.forClass(Record.class);
        verify(recordRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void notifyUserSkipsWhenNoUserId() {
        Map<String, Object> result = execute(Map.of("type", "notify_user"), record(Map.of()));
        assertTrue(result.containsKey("skipped"));
    }

    // il salvataggio e la pubblicazione di NotifyEvent stanno dentro NotificationService.create():
    // qui si verifica solo che l'azione risolva il destinatario e deleghi con i valori giusti
    @Test
    void notifyUserResolvesOwnerTargetAndDelegatesToNotificationService() {
        UUID ownerId = UUID.randomUUID();
        Record r = record(Map.of());
        r.setOwnerId(ownerId);
        Map<String, Object> action = Map.of("type", "notify_user", "target", "owner", "title", "Ciao");
        Map<String, Object> result = execute(action, r);
        assertEquals(ownerId, result.get("notified"));
        verify(notificationService).create(eq(ownerId), eq("Ciao"), isNull(), isNull());
    }

    @Test
    void sendWebhookSkippedWhenUrlMissing() {
        Map<String, Object> result = execute(Map.of("type", "send_webhook"), record(Map.of()));
        assertTrue(result.containsKey("skipped"));
    }

    @Test
    void sendWebhookWaitsWhileOutgoingCommunicationIsPaused() {
        gateOpen = false;
        assertTrue(execute(Map.of("type", "send_webhook", "url", "https://example.test/"), null).containsKey("skipped"));
        verifyNoInteractions(safeHttpClient);
    }

    @Test
    void sendWebhookBlockedBySsrfGuard() {
        Map<String, Object> action = Map.of("type", "send_webhook", "url", "http://169.254.169.254/latest/meta-data");
        Map<String, Object> result = execute(executorWith(new SafeHttpClient("Test CRM")), action, record(Map.of()));
        assertEquals("WORKFLOW_SKIP_URL", result.get("code"));
    }

    // un destinatario spento non deve annullare il salvataggio del record che ha fatto partire il workflow
    @Test
    void sendWebhookReportsAnUnreachableTargetInsteadOfFailing() throws Exception {
        when(safeHttpClient.send(any(), any(), any(), any())).thenThrow(new java.net.ConnectException("refused"));
        Map<String, Object> result = execute(Map.of("type", "send_webhook", "url", "https://hooks.example.test/x"), record(Map.of()));
        assertEquals("destinatario non raggiungibile", result.get("error"));
    }

    @Test
    void sendWebhookSignsTheExactBodyAndUppercasesTheMethod() throws Exception {
        when(safeHttpClient.send(any(), any(), any(), any())).thenReturn(200);
        Map<String, Object> action = Map.of("type", "call_api", "url", "https://hooks.example.test/x", "method", "put", "secret", "s3cret");

        // record null: trigger schedulato senza tipo
        assertEquals(200, execute(action, null).get("status"));

        org.mockito.ArgumentCaptor<String> body = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<Map<String, String>> headers = org.mockito.ArgumentCaptor.captor();
        verify(safeHttpClient).send(eq("PUT"), eq("https://hooks.example.test/x"), body.capture(), headers.capture());
        assertEquals(HmacUtil.sha256Hex("s3cret", body.getValue()), headers.getValue().get("X-Signature"));
    }

    @Test
    void sendEmailSkippedWhenNotConfigured() {
        Map<String, Object> action = Map.of("type", "send_email", "to", "a@b.com");
        Map<String, Object> result = execute(action, record(Map.of()));
        assertEquals("WORKFLOW_SKIP_NO_MAIL", result.get("code"));
    }

    @Test
    void delayActionDoesNotSleepAndReturnsMs() {
        long start = System.currentTimeMillis();
        Map<String, Object> result = execute(Map.of("type", "delay", "ms", 5000), null);
        long elapsed = System.currentTimeMillis() - start;
        assertEquals(5000, result.get("delayed"));
        assertTrue(elapsed < 1000, "delay action non deve dormire davvero (vestigiale, fedele all'originale)");
    }

    @Test
    void unknownActionTypeReturnsUnknown() {
        Map<String, Object> result = execute(Map.of("type", "frobnicate"), null);
        assertEquals("frobnicate", result.get("unknown"));
    }

    // il nome arriva anche dal form pubblico: senza escape chiunque scrive l'HTML di una mail spedita dal nostro dominio
    @Test
    void sendEmailEscapesRecordValuesInTheHtmlBodyOnly() {
        when(emailService.isConfigured()).thenReturn(true);
        Record source = record(Map.of("name", "<a href=\"https://evil.test\">Perch\u00e9 & co</a>\r\nBcc: x@y.z"));
        Map<String, Object> action = Map.of("type", "send_email", "to", "a@b.com",
                "subject", "Nuovo lead: {{record.name}}", "html", "<p title=\"{{record.name}}\">{{record.name}}</p>");

        execute(action, source);

        org.mockito.ArgumentCaptor<String> subject = org.mockito.ArgumentCaptor.captor();
        org.mockito.ArgumentCaptor<String> html = org.mockito.ArgumentCaptor.captor();
        verify(emailService).send(isNull(), eq("a@b.com"), subject.capture(), html.capture());
        String safe = "&lt;a href=&quot;https://evil.test&quot;&gt;Perch\u00e9 &amp; co&lt;/a&gt;\r\nBcc: x@y.z";
        assertEquals("<p title=\"" + safe + "\">" + safe + "</p>", html.getValue());
        // l'oggetto è testo: niente entità, ma nemmeno un a capo che diventi un'altra intestazione
        assertEquals("Nuovo lead: <a href=\"https://evil.test\">Perch\u00e9 & co</a> Bcc: x@y.z", subject.getValue());
    }

    @Test
    void sendEmailDelegatesToEmailService() {
        when(emailService.isConfigured()).thenReturn(true);
        when(emailService.send(isNull(), eq("a@b.com"), eq("Oggetto"), eq("<p>Hi!</p>"))).thenReturn(true);

        Map<String, Object> action = Map.of(
                "type", "send_email", "to", "a@b.com", "subject", "Oggetto", "html", "<p>Hi!</p>"
        );

        Map<String, Object> result = execute(action, record(Map.of()));

        assertEquals(Boolean.TRUE, result.get("email"));
        verify(emailService).send(isNull(), eq("a@b.com"), eq("Oggetto"), eq("<p>Hi!</p>"));
    }

    // nelle opportunità il campo di stato si chiama stage: colonna e campo devono dire la stessa cosa, comunque lo si scriva
    @Test
    void updateRecordKeepsColumnAndStatusFieldTogether() {
        for (String key : List.of("stage", "status")) {
            Record r = record(Map.of("stage", "prospect"));
            r.setStatus("prospect");
            r.setObjectType(objectType("opportunity", field("stage", FieldType.STATUS)));

            execute(Map.of("type", "update_record", "set", Map.of(key, "won")), stored(r));

            assertEquals("won", r.getStatus());
            assertEquals(Map.of("stage", "won"), r.getData());
        }
    }

    @Test
    void updateRecordWithoutStatusLeavesItAlone() {
        Record r = record(Map.of("stage", "prospect"));
        r.setStatus("prospect");
        r.setObjectType(objectType("opportunity", field("stage", FieldType.STATUS), field("name", FieldType.TEXT)));

        execute(Map.of("type", "update_record", "set", Map.of("name", "Tetto")), stored(r));

        assertEquals("prospect", r.getStatus());
        assertEquals(Map.of("stage", "prospect", "name", "Tetto"), r.getData());
    }

    @Test
    void createRecordAcceptsStatusForTheStatusField() {
        when(objectTypeRepository.findByKey("opportunity"))
                .thenReturn(Optional.of(objectType("opportunity", field("stage", FieldType.STATUS))));

        execute(Map.of("type", "create_record", "objectKey", "opportunity", "map", Map.of("status", "won")), null);

        org.mockito.ArgumentCaptor<Record> created = org.mockito.ArgumentCaptor.forClass(Record.class);
        verify(recordRepository).save(created.capture());
        assertEquals("won", created.getValue().getStatus());
        assertEquals(Map.of("stage", "won"), created.getValue().getData());
    }

    private static app.crm.entities.Workflow workflow() {
        app.crm.entities.Workflow wf = new app.crm.entities.Workflow();
        wf.setId(java.util.UUID.randomUUID());
        return wf;
    }
}
