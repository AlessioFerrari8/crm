package app.crm.services;

import app.crm.entities.FieldDef;
import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.entities.RecordLink;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordLinkRepository;
import app.crm.repositories.RecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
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
// invocata sia dall'esecutore lineare (WorkflowEngine) sia dal GraphWorkflowRunner per i nodi
// "action". Niente RecordValidator.validate() sui record creati da workflow (l'originale non
// valida, fedelmente non lo facciamo nemmeno qui); niente RecordsService per i create (i record
// creati da un'azione NON pubblicano RecordCreatedEvent e non vengono audit-loggati, esattamente
// come l'originale che scrive via Prisma diretto invece che tramite il service applicativo - un
// workflow non fa scatenare a cascata altri workflow sullo stesso evento, limite consapevole
// dell'originale, non un bug del porting).
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowActionExecutor {

    // azioni che portano dati fuori dal CRM: saltate se il record è stato scritto via MCP (vedi McpOrigin)
    private static final Set<String> OUTBOUND = Set.of("send_email", "send_webhook", "call_api", "create_nps_response");

    private final ObjectTypeRepository objectTypeRepository;
    private final RecordRepository recordRepository;
    private final RecordLinkRepository recordLinkRepository;
    private final RecordValidator recordValidator;
    private final ConditionEvaluator conditionEvaluator;
    // niente ApplicationEventPublisher qui: NotifyEvent lo pubblica NotificationService.create()
    private final SafeHttpClient safeHttpClient;
    private final ObjectMapper objectMapper;
    private final EmailService emailService;
    private final NotificationService notificationService;
    private final NpsService npsService;

    @Value("${app.name}")
    private String appName;

    @Transactional
    public Map<String, Object> execute(Map<String, Object> action, Record record) {
        String type = String.valueOf(action.get("type"));
        if (McpOrigin.isActive() && OUTBOUND.contains(type)) {
            return Map.of("skipped", "record scritto via MCP: nessun invio all'esterno");
        }
        return switch (type) {
            case "update_record" -> updateRecord(action, record);
            case "create_record" -> createRecord(action, record);
            case "create_link" -> createLink(action, record);
            case "create_task" -> createTaskOrReminder("task", action, record);
            case "create_reminder" -> createTaskOrReminder("reminder", action, record);
            case "create_calendar_event" -> createCalendarEvent(action, record);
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

    @SuppressWarnings("unchecked")
    private Map<String, Object> updateRecord(Map<String, Object> action, Record record) {
        if (record == null) {
            return Map.of("skipped", true);
        }
        Map<String, Object> set = (Map<String, Object>) action.getOrDefault("set", Map.of());
        Map<String, Object> data = new LinkedHashMap<>(record.getData() != null ? record.getData() : Map.of());
        data.putAll(set);
        record.setData(data);
        // un workflow a orario passa un record letto fuori da questa transazione: i campi del suo tipo non si possono più leggere
        objectTypeRepository.findById(record.getObjectType().getId()).ifPresent(record::setObjectType);
        InvoiceAmount.align(record.getObjectType(), data);
        writeStatus(record, set);
        recordRepository.save(record);
        return Map.of("updated", record.getId());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> createRecord(Map<String, Object> action, Record record) {
        ObjectType obj = objectTypeRepository.findByKey(String.valueOf(action.get("objectKey"))).orElse(null);
        if (obj == null) {
            return Map.of("error", "object inesistente");
        }
        Map<String, Object> map = (Map<String, Object>) action.getOrDefault("map", Map.of());
        Map<String, Object> data = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : map.entrySet()) {
            data.put(e.getKey(), e.getValue() instanceof String tpl ? conditionEvaluator.interpolate(tpl, record) : e.getValue());
        }
        InvoiceAmount.align(obj, data);
        Record created = new Record();
        created.setObjectType(obj);
        created.setTitle(recordValidator.deriveTitle(obj.getFields(), data));
        created.setData(data);
        writeStatus(created, data);
        recordRepository.save(created);
        return Map.of("created", created.getId());
    }

    // "status" nell'azione vale per il campo di stato del tipo, che può avere un'altra chiave (stage, nelle opportunità).
    // Se il tipo ha anche un campo "status" suo, ognuno resta quello che è
    private static void writeStatus(Record record, Map<String, Object> written) {
        List<FieldDef> fields = record.getObjectType().getFields();
        String key = RecordStatus.field(fields).map(FieldDef::getKey).orElse("status");
        boolean alias = fields.stream().noneMatch(f -> "status".equals(f.getKey()));
        Object status = written.get(alias && !written.containsKey(key) ? "status" : key);
        if (status == null) return;
        if (alias && !"status".equals(key)) record.getData().remove("status");
        RecordStatus.write(record, String.valueOf(status));
    }

    private Map<String, Object> createLink(Map<String, Object> action, Record record) {
        Object targetId = action.get("_targetId");
        if (record == null || targetId == null) {
            return Map.of("skipped", true);
        }
        RecordLink link = new RecordLink();
        link.setSource(record);
        link.setTarget(recordRepository.getReferenceById(UUID.fromString(String.valueOf(targetId))));
        link.setRelationKey(String.valueOf(action.get("relationKey")));
        recordLinkRepository.save(link);
        return Map.of("linked", true);
    }

    private Map<String, Object> createTaskOrReminder(String key, Map<String, Object> action, Record record) {
        ObjectType obj = objectTypeRepository.findByKey(key).orElse(null);
        if (obj == null) {
            return Map.of("error", "object inesistente");
        }
        String title = conditionEvaluator.interpolate(String.valueOf(action.getOrDefault("title", "Nuovo")), record);

        Object dueFieldName = action.get("dueField");
        Object fromField = dueFieldName != null && record != null && record.getData() != null
                ? record.getData().get(String.valueOf(dueFieldName)) : null;
        Instant due;
        if (fromField != null) {
            due = ConditionEvaluator.parseDate(fromField);
            if (due == null) {
                return Map.of("skipped", "data non leggibile in " + dueFieldName);
            }
            Object offsetDays = action.get("offsetDays");
            if (offsetDays != null) {
                due = due.minus(((Number) offsetDays).longValue(), ChronoUnit.DAYS);
            }
        } else {
            long delayHours = action.get("delayHours") != null ? ((Number) action.get("delayHours")).longValue() : 24;
            due = Instant.now().plus(delayHours, ChronoUnit.HOURS);
        }
        String dueAt = due.toString();

        Map<String, Object> data;
        String status = null;
        if ("reminder".equals(key)) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("title", title);
            d.put("dueAt", dueAt);
            d.put("done", false);
            d.put("sourceId", record != null ? record.getId() : null);
            d.put("sourceObject", action.get("_objectKey"));
            data = d;
        } else {
            status = "todo";
            data = Map.of("title", title, "status", "todo", "dueDate", dueAt);
        }

        Record created = new Record();
        created.setObjectType(obj);
        created.setTitle(title);
        created.setData(data);
        if (status != null) RecordStatus.write(created, status);
        recordRepository.save(created);
        return Map.of("created", created.getId());
    }

    private Map<String, Object> createCalendarEvent(Map<String, Object> action, Record record) {
        ObjectType obj = objectTypeRepository.findByKey("calendar_event").orElse(null);
        if (obj == null) {
            return Map.of("error", "object inesistente");
        }
        String title = conditionEvaluator.interpolate(String.valueOf(action.getOrDefault("title", "Evento")), record);
        Object startFieldName = action.get("startField");
        Object fromField = startFieldName != null && record != null && record.getData() != null
                ? record.getData().get(String.valueOf(startFieldName)) : null;
        Instant start = fromField != null ? ConditionEvaluator.parseDate(fromField) : Instant.now().plus(1, ChronoUnit.DAYS);
        if (start == null) {
            return Map.of("skipped", "data non leggibile in " + startFieldName);
        }
        Instant end = start.plus(1, ChronoUnit.HOURS);

        Record created = new Record();
        created.setObjectType(obj);
        created.setTitle(title);
        created.setData(Map.of("title", title, "start", start.toString(), "end", end.toString()));
        recordRepository.save(created);
        return Map.of("created", created.getId());
    }

    private Map<String, Object> notifyUser(Map<String, Object> action, Record record) {
        UUID userId = "owner".equals(action.get("target"))
                ? (record != null ? record.getOwnerId() : null)
                : (action.get("userId") != null ? UUID.fromString(String.valueOf(action.get("userId"))) : null);
        if (userId == null) {
            return Map.of("skipped", true);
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
            return Map.of("skipped", "no key/to");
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
        if (survey == null) return Map.of("skipped", "no surveyId");
        UUID contactId = "contact".equals(record.getObjectType().getKey()) ? record.getId() : relationId(record, "contact");
        if (contactId == null) return Map.of("skipped", "no contact");
        boolean sent = npsService.invite(UUID.fromString(survey.toString()), contactId).isPresent();
        return Map.of("nps", sent ? "sent" : "skipped (cooldown, opt-out o email mancante)");
    }

    private UUID relationId(Record record, String key) {
        Object v = record.getData() == null ? null : record.getData().get(key);
        if (v instanceof Collection<?> c) v = c.isEmpty() ? null : c.iterator().next();
        return v == null || v.toString().isBlank() ? null : UUID.fromString(v.toString());
    }

    private Map<String, Object> sendWebhook(Map<String, Object> action, Record record) {
        Object url = action.get("url");
        if (url == null) {
            return Map.of("skipped", true);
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
            return Map.of("skipped", "url non consentito (SSRF)");
        } catch (IOException e) {
            // non si rilancia: l'azione gira nella transazione di chi sta salvando il record, e un destinatario spento
            // impedirebbe di salvarlo
            log.warn("Webhook di un workflow non consegnato: {}", e.toString());
            return Map.of("error", "destinatario non raggiungibile");
        }
    }
}
