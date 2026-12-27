package it.northleap.backend.services;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Resend finto: un server HTTP locale, mai il servizio vero
class ResendMailTransportTest {

    private final ResendMailTransport transport = new ResendMailTransport();
    private HttpServer server;
    private String received;
    private int status = 200;
    private String answer = "{\"id\":\"1\"}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/emails", exchange -> {
            received = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        ReflectionTestUtils.setField(transport, "endpoint",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/emails");
        ReflectionTestUtils.setField(transport, "apiKey", "re_secret_key");
        ReflectionTestUtils.setField(transport, "fromEmail", "crm@example.com");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsTheTextPartAndTheHeadersWithoutLineBreaks() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("List-Unsubscribe", "<https://example.com/u/1>");
        headers.put("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
        headers.put("In-Reply-To", "<a@example.com>\r\nBcc: x@example.com");
        headers.put("References\r\nX-Evil", "<a@example.com>");

        transport.sendMessage(new MailTransport.Outgoing("to@example.com", "Ciao", "<p>Ciao</p>", "Ciao", headers));

        Map<?, ?> sent = new ObjectMapper().readValue(received, Map.class);
        assertEquals("crm@example.com", sent.get("from"));
        assertEquals("Ciao", sent.get("text"));
        assertEquals(Map.of("List-Unsubscribe", "<https://example.com/u/1>",
                "List-Unsubscribe-Post", "List-Unsubscribe=One-Click",
                "In-Reply-To", "<a@example.com> Bcc: x@example.com",
                "ReferencesX-Evil", "<a@example.com>"), sent.get("headers"));
    }

    @Test
    void aRefusalSaysWhyWithoutTheKey() {
        status = 422;
        answer = "{\"message\":\"Invalid `to` field, key re_secret_key\"}";

        var refused = assertThrows(IllegalStateException.class, () -> transport.sendMessage(
                new MailTransport.Outgoing("nope", "Ciao", "<p>Ciao</p>", "Ciao", Map.of())));

        assertTrue(refused.getMessage().contains("422"), refused.getMessage());
        assertTrue(refused.getMessage().contains("Invalid `to` field"), refused.getMessage());
        assertFalse(refused.getMessage().contains("re_secret_key"));
        assertFalse(transport.send("nope", "Ciao", "<p>Ciao</p>"));
    }
}
