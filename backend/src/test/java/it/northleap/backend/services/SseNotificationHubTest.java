package it.northleap.backend.services;

import it.northleap.backend.events.TokensRevoked;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SseNotificationHubTest {

    @Test
    void revokingTheTokensClosesTheOpenConnections() {
        SseNotificationHub hub = new SseNotificationHub();
        UUID gone = UUID.randomUUID();
        SseEmitter closed = hub.register(gone);
        SseEmitter open = hub.register(UUID.randomUUID());

        hub.onTokensRevoked(new TokensRevoked(gone));

        assertThrows(IllegalStateException.class, () -> closed.send("ciao"));
        assertDoesNotThrow(() -> open.send("ciao"));
    }
}
