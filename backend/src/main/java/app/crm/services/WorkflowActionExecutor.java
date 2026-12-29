package app.crm.services;

import app.crm.dtos.ObjectTypeView;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import app.crm.modules.ModuleService;
import app.crm.entities.FieldDef;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.entities.RecordLink;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordLinkRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Porting di WorkflowEngine.execute() (workflow.engine.ts): un'azione di workflow alla volta,
// invocata sia da WorkflowRunner sia dal GraphWorkflowRunner per i nodi
// "action". I record li scrive RecordWriter come per chiunque altro, a nome del sistema.
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowActionExecutor {

    // azioni che portano dati fuori dal CRM: saltate se il record è stato scritto via MCP (vedi WorkflowChain)
    private static final Set<String> OUTBOUND = Set.of("send_email", "send_webhook", "call_api", "create_nps_response");

    private final ObjectTypeRepository objectTypeRepository;
    private final RecordRepository recordRepository;
    private final RecordLinkRepository recordLinkRepository;
    private final RecordWriter recordWriter;
    private final ConditionEvaluator conditionEvaluator;
    // niente ApplicationEventPublisher qui: NotifyEvent lo pubblica NotificationService.create()
    private final SafeHttpClient safeHttpClient;
    private final ObjectMapper objectMapper;
    private final EmailService emailService;
    private final NotificationService notificationService;
    private final NpsService npsService;
    private final OutboundGate outboundGate;
    private final ModuleService moduleService;
    private final Messages messages;

    @Value("${app.name}")
    private String appName;

    // given: quello che ha in mano chi esegue i passi, letto fuori da questa transazione
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Map<String, Object> execute(Map<String, Object> action, Record given, WorkflowExecution execution) {
        String type = String.valueOf(action.get("type"));
        if (execution.chain().startedByAssistant() && OUTBOUND.contains(type)) {
            return skipped("WORKFLOW_SKIP_ASSISTANT", Map.of());
        }
        Record record = given == null ? null : recordRepository.findById(given.getId()).orElse(null);
        if (given != null && record == null) {
            return skipped("WORKFLOW_SKIP_DELETED", Map.of());
        }
        String off = writtenType(type, action, record);
        if (off != null && !moduleService.isTypeEnabled(off)) {
            return skippedTypeOff(off);
        }
        return switch (type) {
            case "update_record" -> updateRecord(action, record, given, execution);
            case "create_record" -> createRecord(action, record, execution);
            case "create_link" -> createLink(action, record);
            case "create_task" -> createTaskOrReminder("task", action, record, execution);
            case "create_reminder" -> createTaskOrReminder("reminder", action, record, execution);
            case "create_calendar_event" -> createCalendarEvent(action, record, execution);
            case "notify_user" -> notifyUser(action, record);
            case "send_email" -> sendEmail(action, record);
            case "create_nps_response" -> createNpsResponse(action, record);
            case "send_webhook", "call_api" -> sendWebhook(action, record);
            // l'originale non dorme qui: il vero sleep accade solo nei nodi "delay" del grafo
            // (graph-runner.ts), mai in questo switch lineare - questo case e' vestigiale, non un bug
            case "delay" -> Map.of("delayed", action.getOrDefault("ms", 0));
            default -> Map.of("unknown", type);
        };
    }

    // skipped è la frase in italiano, per il registro; code e params servono a ridirla nella lingua di chi legge
    private Map<String, Object> skipped(String code, Map<String, Object> params) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("skipped", messages.text(code, params, RequestLanguage.DEFAULT));
        result.put("code", code);
        result.put("params", params);
        return result;
    }

    Map<String, Object> skippedTypeOff(String key) {
        String label = objectTypeRepository.findByKey(key)
                .map(t -> ObjectTypeView.label(t, RequestLanguage.DEFAULT)).orElse(key);
        Map<String, Object> result = skipped("WORKFLOW_TYPE_OFF", Map.of("type", label));
        result.put("typeKey", key);
        return result;
    }

    // il tipo del record che l'azione crea o modifica, null se non ne scrive
    private static String writtenType(String type, Map<String, Object> action, Record record) {
        return switch (type) {
            case "update_record" -> record == null ? null : record.getObjectType().getKey();
            case "create_record" -> String.valueOf(action.get("objectKey"));
            case "create_task" -> "task";
            case "create_reminder" -> "reminder";
            case "create_calendar_event" -> "calendar_event";
            default -> null;
        };
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> updateRecord(Map<String, Object> action, Record record, Record given, WorkflowExecution execution) {
        if (record == null) {
            return skipped("WORKFLOW_SKIP_NO_RECORD", Map.of());
        }
        Map<String, Object> set = (Map<String, Object>) action.getOrDefault("set", Map.of());
        recordWriter.update(Actor.SYSTEM, record, set, new WriteOptions(null, statusAlias(record.getObjectType(), set),
                null, null, WriteOrigin.WORKFLOW, true, execution.chain()));
        // le condizioni dei passi successivi guardano ancora quello
        given.setTitle(record.getTitle());
        given.setStatus(record.getStatus());
        given.setData(record.getData());
        return Map.of("updated", record.getId());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> createRecord(Map<String, Object> action, Record record, WorkflowExecution execution) {
        ObjectType obj = objectTypeRepository.findByKey(String.valueOf(action.get("objectKey"))).orElse(null);
        if (obj == null) {
            return Map.of("error", "object inesistente");
        }
        Map<String, Object> map = (Map<String, Object>) action.getOrDefault("map", Map.of());
        Map<String, Object> data = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : map.entrySet()) {
            data.put(e.getKey(), e.getValue() instanceof String tpl ? conditionEvaluator.interpolate(tpl, record) : e.getValue());
        }
        return Map.of("created", create(obj, data, statusAlias(obj, data), record, execution).getId());
    }

    // chi possiede il record di partenza segue anche quello che ne nasce
    private Record create(ObjectType type, Map<String, Object> data, String status, Record source, WorkflowExecution execution) {
        return recordWriter.create(Actor.SYSTEM, type, data, new WriteOptions(null, status,
                source != null ? source.getOwnerId() : null, null, WriteOrigin.WORKFLOW, true, execution.chain()));
    }

    // "status" nell'azione vale per il campo di stato del tipo, che può avere un'altra chiave (stage, nelle opportunità).
    // Se il tipo ha anche un campo "status" suo, ognuno resta quello che è
    private static String statusAlias(ObjectType type, Map<String, Object> written) {
        List<FieldDef> fields = type.getFields();
        String key = RecordStatus.field(fields).map(FieldDef::getKey).orElse("status");
        if (written.containsKey(key) && !"status".equals(key)) return null;
        if (!"status".equals(key) && fields.stream().anyMatch(f -> "status".equals(f.getKey()))) return null;
        Object status = written.get("status");
        return status == null || status.toString().isBlank() ? null : status.toString();
    }

    private Map<String, Object> createLink(Map<String, Object> action, Record record) {
        Object targetId = action.get("_targetId");
        if (record == null || targetId == null) {
            return skipped("WORKFLOW_SKIP_NO_RECORD", Map.of());
        }
        RecordLink link = new RecordLink();
        link.setSource(record);
        link.setTarget(recordRepository.getReferenceById(UUID.fromString(String.valueOf(targetId))));
        link.setRelationKey(String.valueOf(action.get("relationKey")));
        recordLinkRepository.save(link);
        return Map.of("linked", true);
    }

    private Map<String, Object> createTaskOrReminder(String key, Map<String, Object> action, Record record,
                                                     WorkflowExecution execution) {
        ObjectType obj = objectTypeRepository.findByKey(key).orElse(null);
        if (obj == null) {
            return Map.of("error", "object inesistente");
        }
        String title = conditionEvaluator.interpolate(String.valueOf(action.getOrDefault("title", "Nuovo")), record);

        Object dueFieldName = action.get("dueField");
        Object fromField = dueFieldName != null && record != null && record.getData() != null
                ? record.getData().get(String.valueOf(dueFieldName)) : null;
        Instant due;
        // il giorno da cui nasce il promemoria, non l'ora: rimandare di un'ora un appuntamento non ne vuole un altro
        String sourceDue;
        if (fromField != null) {
            due = conditionEvaluator.parseDate(fromField);
            if (due == null) {
                return skipped("WORKFLOW_SKIP_BAD_DATE", Map.of("field", dueFieldName));
            }
            sourceDue = conditionEvaluator.dayOf(due).toString();
            Object offsetDays = action.get("offsetDays");
            if (offsetDays != null) {
                due = due.minus(((Number) offsetDays).longValue(), ChronoUnit.DAYS);
            }
        } else {
            long delayHours = action.get("delayHours") != null ? ((Number) action.get("delayHours")).longValue() : 24;
            due = Instant.now().plus(delayHours, ChronoUnit.HOURS);
            sourceDue = conditionEvaluator.dayOf(due).toString();
        }
        String dueAt = due.toString();

        String workflow = execution.workflowId().toString();
        String sourceObject = record != null ? record.getObjectType().getKey() : null;
        String sourceId = record != null ? record.getId().toString() : null;
        String position = execution.position(action);
        if (record != null) {
            // due esecuzioni insieme sullo stesso record: la seconda aspetta qui, e poi trova quello che ha creato la prima
            recordRepository.lockAll(List.of(record.getId()));
            Set<UUID> mine = execution.created().isEmpty() ? Set.of(new UUID(0, 0)) : execution.created();
            if (recordRepository.existsFromWorkflow(obj.getId(), workflow, sourceObject, sourceId, sourceDue, position, mine)) {
                return skipped("WORKFLOW_SKIP_ALREADY_CREATED", Map.of("day", sourceDue));
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", title);
        data.put("sourceWorkflow", workflow);
        data.put("sourceObject", sourceObject);
        data.put("sourceId", sourceId);
        data.put("sourceDue", sourceDue);
        data.put("sourceAction", position);
        if ("reminder".equals(key)) {
            data.put("dueAt", dueAt);
            data.put("done", false);
        } else {
            data.put("status", "todo");
            data.put("dueDate", dueAt);
        }
        UUID id = create(obj, data, null, record, execution).getId();
        execution.created().add(id);
        return Map.of("created", id);
    }

    private Map<String, Object> createCalendarEvent(Map<String, Object> action, Record record, WorkflowExecution execution) {
        ObjectType obj = objectTypeRepository.findByKey("calendar_event").orElse(null);
        if (obj == null) {
            return Map.of("error", "object inesistente");
        }
        String title = conditionEvaluator.interpolate(String.valueOf(action.getOrDefault("title", "Evento")), record);
        Object startFieldName = action.get("startField");
        Object fromField = startFieldName != null && record != null && record.getData() != null
                ? record.getData().get(String.valueOf(startFieldName)) : null;
        Instant start = fromField != null ? conditionEvaluator.parseDate(fromField) : Instant.now().plus(1, ChronoUnit.DAYS);
        if (start == null) {
            return skipped("WORKFLOW_SKIP_BAD_DATE", Map.of("field", startFieldName));
        }
        Instant end = start.plus(1, ChronoUnit.HOURS);

        Map<String, Object> data = Map.of("title", title, "start", start.toString(), "end", end.toString());
        return Map.of("created", create(obj, data, null, record, execution).getId());
    }

    private Map<String, Object> notifyUser(Map<String, Object> action, Record record) {
        UUID userId = "owner".equals(action.get("target"))
                ? (record != null ? record.getOwnerId() : null)
                : (action.get("userId") != null ? UUID.fromString(String.valueOf(action.get("userId"))) : null);
        if (userId == null) {
            return skipped("WORKFLOW_SKIP_NO_USER", Map.of());
        }
        notificationService.create(
                userId, conditionEvaluator.interpolate(String.valueOf(action.getOrDefault("title", "Notifica")), record),
                action.get("body") != null
                        ? conditionEvaluator.interpolate(String.valueOf(action.get("body")), record) : null,
                action.get("link") != null ? String.valueOf(action.get("link")) : null);
        return Map.of("notified", userId);
    }

    private Map<String, Object> sendEmail(Map<String, Object> action, Record record) {
        String to = action.get("to") != null ? conditionEvaluator.interpolate(String.valueOf(action.get("to")), record) : "";
        if (to.isBlank() || !emailService.isConfigured()) {
            return skipped(to.isBlank() ? "WORKFLOW_SKIP_NO_RECIPIENT" : "WORKFLOW_SKIP_NO_MAIL", Map.of());
        }
        String subject = conditionEvaluator.interpolate(String.valueOf(action.getOrDefault("subject", appName)), record)
                .replaceAll("[\\r\\n]+", " ");
        String html = action.get("html") != null
                ? conditionEvaluator.interpolateHtml(String.valueOf(action.get("html")), record)
                : "<p>Template: " + action.getOrDefault("template", "default") + "</p>";
        String from = action.get("from") != null ? String.valueOf(action.get("from")) : null;

        boolean sent = emailService.send(from, to, subject, html);
        return Map.of("email", sent);
    }

    // ON_TICKET_CLOSED è un workflow (field.changed su status) con questa azione: tutta l'integrazione è questo case.
    // Il contatto è il record stesso o la sua relation "contact"
    private Map<String, Object> createNpsResponse(Map<String, Object> action, Record record) {
        Object survey = action.get("surveyId");
        if (survey == null) return skipped("WORKFLOW_SKIP_NO_SURVEY", Map.of());
        UUID contactId = "contact".equals(record.getObjectType().getKey()) ? record.getId() : relationId(record, "contact");
        if (contactId == null) return skipped("WORKFLOW_SKIP_NO_CONTACT", Map.of());
        boolean sent = npsService.invite(UUID.fromString(survey.toString()), contactId).isPresent();
        return sent ? Map.of("nps", "sent") : skipped("WORKFLOW_SKIP_NPS", Map.of());
    }

    private UUID relationId(Record record, String key) {
        Object v = record.getData() == null ? null : record.getData().get(key);
        if (v instanceof Collection<?> c) v = c.isEmpty() ? null : c.iterator().next();
        return v == null || v.toString().isBlank() ? null : UUID.fromString(v.toString());
    }

    private Map<String, Object> sendWebhook(Map<String, Object> action, Record record) {
        Object url = action.get("url");
        if (url == null) {
            return skipped("WORKFLOW_SKIP_NO_URL", Map.of());
        }
        if (!outboundGate.open()) {
            return skipped("OUTBOUND_CLOSED", Map.of());
        }
        // non Map.of: con un trigger schedulato senza tipo il record è null
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", action.getOrDefault("event", "workflow"));
        payload.put("record", record);
        String bodyJson = objectMapper.writeValueAsString(payload);
        String method = String.valueOf(action.getOrDefault("method", "POST")).toUpperCase(Locale.ROOT);
        Object secret = action.get("secret");
        Map<String, String> headers = secret == null ? Map.of()
                : Map.of("X-Signature", HmacUtil.sha256Hex(String.valueOf(secret), bodyJson));
        try {
            return Map.of("status", safeHttpClient.send(method, String.valueOf(url), bodyJson, headers));
        } catch (SafeUrlValidator.BlockedUrlException e) {
            return skipped("WORKFLOW_SKIP_URL", Map.of());
        } catch (IOException e) {
            // non si rilancia: un destinatario spento non deve fermare i passi dopo
            log.warn("Webhook di un workflow non consegnato: {}", e.toString());
            return Map.of("error", "destinatario non raggiungibile");
        }
    }
}
