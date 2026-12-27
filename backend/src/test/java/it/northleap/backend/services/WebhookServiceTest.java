package it.northleap.backend.services;

import it.northleap.backend.entities.Webhook;
import it.northleap.backend.entities.WebhookDirection;
import it.northleap.backend.events.WebhookReceivedEvent;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.exceptions.RbacDeniedException;
import it.northleap.backend.repositories.WebhookDeliveryRepository;
import it.northleap.backend.repositories.WebhookRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebhookServiceTest {

    @Mock
    private WebhookRepository webhookRepository;
    @Mock
    private ApplicationEventPublisher events;
    @Mock
    private WebhookDeliveryRepository deliveries;

    private final SecretCipher cipher = new SecretCipher("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=", "");
    private WebhookService service;

    @BeforeEach
    void setUp() {
        service = new WebhookService(webhookRepository, events, JsonMapper.builder().build(), cipher, deliveries);
    }

    private Webhook inboundWebhook(String secret) {
        Webhook w = new Webhook();
        w.setId(UUID.randomUUID());
        w.setDirection(WebhookDirection.INBOUND);
        w.setSecret(secret);
        w.setActive(true);
        return w;
    }

    @Test
    void receiveAcceptsValidSignature() {
        Webhook hook = inboundWebhook("topsecret");
        when(webhookRepository.findById(hook.getId())).thenReturn(Optional.of(hook));
        Map<String, Object> body = Map.of("event", "test");
        String json = JsonMapper.builder().build().writeValueAsString(body);
        String validSignature = HmacUtil.sha256Hex("topsecret", json);
        when(deliveries.remember(validSignature)).thenReturn(1);

        Map<String, Object> result = service.receive(hook.getId(), validSignature, body);

        assertEquals(true, result.get("received"));
        verify(events).publishEvent(new WebhookReceivedEvent(hook.getId(), body));
    }

    @Test
    void receiveAcceptsAnEncryptedSecretAndIgnoresTheSameDeliveryTwice() {
        Webhook hook = inboundWebhook(cipher.encrypt("topsecret"));
        when(webhookRepository.findById(hook.getId())).thenReturn(Optional.of(hook));
        Map<String, Object> body = Map.of("event", "test");
        String signature = HmacUtil.sha256Hex("topsecret", "{\"event\":\"test\"}");
        when(deliveries.remember(signature)).thenReturn(1, 0);

        service.receive(hook.getId(), signature, body);
        Map<String, Object> second = service.receive(hook.getId(), signature, body);

        assertEquals(true, second.get("duplicate"));
        verify(events).publishEvent(new WebhookReceivedEvent(hook.getId(), body));
    }

    // chi legge il database (o un suo backup) non deve poter firmare consegne
    @Test
    void secretsSavedInClearAreEncryptedAtStartup() {
        Webhook old = inboundWebhook("topsecret");
        String encrypted = cipher.encrypt("altro");
        Webhook current = inboundWebhook(encrypted);
        when(webhookRepository.findAll()).thenReturn(List.of(old, current));

        service.encryptOldSecrets();

        assertEquals("topsecret", cipher.decrypt(old.getSecret()));
        assertEquals(encrypted, current.getSecret());
    }

    @Test
    void receiveRejectsInvalidSignature() {
        Webhook hook = inboundWebhook("topsecret");
        when(webhookRepository.findById(hook.getId())).thenReturn(Optional.of(hook));

        assertThrows(RbacDeniedException.class, () -> service.receive(hook.getId(), "wrong-signature", Map.of("event", "test")));
        verify(events, never()).publishEvent(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void receiveRejectsMissingSignature() {
        Webhook hook = inboundWebhook("topsecret");
        when(webhookRepository.findById(hook.getId())).thenReturn(Optional.of(hook));

        assertThrows(RbacDeniedException.class, () -> service.receive(hook.getId(), null, Map.of("event", "test")));
    }

    @Test
    void receiveRejectsOutboundWebhook() {
        Webhook hook = inboundWebhook("topsecret");
        hook.setDirection(WebhookDirection.OUTBOUND);
        when(webhookRepository.findById(hook.getId())).thenReturn(Optional.of(hook));

        assertThrows(NotFoundException.class, () -> service.receive(hook.getId(), "anything", Map.of()));
    }

    @Test
    void receiveRejectsInactiveWebhook() {
        Webhook hook = inboundWebhook("topsecret");
        hook.setActive(false);
        when(webhookRepository.findById(hook.getId())).thenReturn(Optional.of(hook));

        assertThrows(NotFoundException.class, () -> service.receive(hook.getId(), "anything", Map.of()));
    }

    @Test
    void receiveRejectsUnknownWebhook() {
        UUID id = UUID.randomUUID();
        when(webhookRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service.receive(id, "anything", Map.of()));
    }

    @Test
    void listDoesNotExposeTheSecret() {
        Webhook hook = inboundWebhook("topsecret");
        when(webhookRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(hook));

        var result = service.list();

        assertEquals(1, result.size());
        assertEquals(hook.getId(), result.get(0).id());
        // WebhookSummary non ha proprio un campo secret - se questo compila e' gia' una garanzia,
        // ma verifichiamo anche che gli altri campi siano popolati correttamente
        assertEquals(hook.isActive(), result.get(0).active());
    }
}
