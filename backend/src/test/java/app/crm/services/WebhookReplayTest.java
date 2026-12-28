package app.crm.services;

import app.crm.AbstractWebTest;
import app.crm.dtos.CreateWebhookDto;
import app.crm.entities.AuditLog;
import app.crm.entities.Webhook;
import app.crm.entities.WebhookDirection;
import app.crm.repositories.AuditLogRepository;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.WebhookRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Chi intercetta una consegna firmata non può rifare la firma, ma può rimandarla uguale quante volte vuole
@Transactional
class WebhookReplayTest extends AbstractWebTest {

    private static final String SECRET = "segreto-cal";

    @Autowired private CalcomWebhookService calcom;
    @Autowired private WebhookService webhooks;
    @Autowired private WebhookRepository webhookRepository;
    @Autowired private ObjectTypeRepository objectTypeRepository;
    @Autowired private RecordQueryService recordQueryService;
    @Autowired private AuditLogRepository audit;
    @Autowired private EntityManager entityManager;

    private final String uid = UUID.randomUUID().toString();

    @BeforeEach
    void configure() {
        ReflectionTestUtils.setField(AopTestUtils.<Object>getUltimateTargetObject(calcom), "webhookSecret", SECRET);
    }

    @AfterEach
    void reset() {
        ReflectionTestUtils.setField(AopTestUtils.<Object>getUltimateTargetObject(calcom), "webhookSecret", "");
    }

    private ResultActions booking(String trigger, String createdAt) throws Exception {
        String body = """
                {"triggerEvent":"%s","createdAt":"%s","payload":{"uid":"%s","title":"Demo","startTime":"2026-12-28T09:00:00Z"}}
                """.formatted(trigger, createdAt, uid);
        return mvc.perform(post("/api/integrations/calcom/webhook").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Cal-Signature-256", HmacUtil.sha256Hex(SECRET, body))).andExpect(status().isOk());
    }

    private boolean booked() {
        entityManager.flush();
        return recordQueryService.findIdByFieldValue(objectTypeRepository.findByKey("calendar_event").orElseThrow().getId(), "externalId", uid)
                .isPresent();
    }

    @Test
    void una_prenotazione_cancellata_non_torna_rimandando_la_consegna_di_prima() throws Exception {
        booking("BOOKING_CREATED", "2026-12-26T10:00:00Z").andExpect(jsonPath("$.ok").value(true));
        assertThat(booked()).isTrue();
        booking("BOOKING_CANCELLED", "2026-12-26T11:00:00Z");
        assertThat(booked()).isFalse();

        booking("BOOKING_CREATED", "2026-12-26T10:00:00Z").andExpect(jsonPath("$.duplicate").value(true));

        assertThat(booked()).isFalse();
    }

    @Test
    void la_prenotazione_lascia_una_storia_e_spostarla_non_ne_crea_un_altra() throws Exception {
        booking("BOOKING_CREATED", "2026-12-26T10:00:00Z");
        UUID id = event();
        booking("BOOKING_RESCHEDULED", "2026-12-26T11:00:00Z");
        assertThat(event()).isEqualTo(id);
        booking("BOOKING_CANCELLED", "2026-12-26T12:00:00Z");
        entityManager.flush();

        // rimandare gli stessi dati non è una modifica
        assertThat(audit.findTop100ByResourceAndResourceIdOrderByCreatedAtDesc("calendar_event", id.toString()))
                .extracting(AuditLog::getAction).containsExactlyInAnyOrder("create", "delete");
    }

    private UUID event() {
        entityManager.flush();
        return recordQueryService.findIdByFieldValue(objectTypeRepository.findByKey("calendar_event").orElseThrow().getId(), "externalId", uid)
                .orElseThrow();
    }

    @Test
    void una_consegna_nuova_passa() throws Exception {
        booking("BOOKING_CREATED", "2026-12-26T10:00:00Z");
        booking("BOOKING_CANCELLED", "2026-12-26T11:00:00Z");

        booking("BOOKING_CREATED", "2026-12-26T12:00:00Z");

        assertThat(booked()).isTrue();
    }

    @Test
    void il_webhook_generico_consegna_una_volta_sola() throws Exception {
        CreateWebhookDto dto = new CreateWebhookDto();
        dto.setDirection(WebhookDirection.INBOUND);
        dto.setName("Magazzino");
        var created = webhooks.create(dto);
        entityManager.flush();

        // chi lo crea vede il segreto, il database no
        assertThat(created.secret()).matches("[0-9a-f]{48}");
        Webhook saved = webhookRepository.findById(created.id()).orElseThrow();
        assertThat(saved.getSecret()).startsWith("v1.").doesNotContain(created.secret());

        String body = "{\"event\":\"stock\"}";
        String signature = HmacUtil.sha256Hex(created.secret(), body);
        mvc.perform(post("/api/webhooks/in/" + created.id()).contentType(MediaType.APPLICATION_JSON).content(body).header("X-Signature", signature))
                .andExpect(status().isOk()).andExpect(jsonPath("$.received").value(true)).andExpect(jsonPath("$.duplicate").doesNotExist());
        mvc.perform(post("/api/webhooks/in/" + created.id()).contentType(MediaType.APPLICATION_JSON).content(body).header("X-Signature", signature))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(true));
    }
}
