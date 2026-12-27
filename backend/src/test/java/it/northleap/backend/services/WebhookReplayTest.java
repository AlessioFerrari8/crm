package it.northleap.backend.services;

import it.northleap.backend.AbstractWebTest;
import it.northleap.backend.dtos.CreateWebhookDto;
import it.northleap.backend.entities.Webhook;
import it.northleap.backend.entities.WebhookDirection;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.repositories.WebhookRepository;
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
