package it.northleap.backend.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class ResendMailTransport implements MailTransport {
    private static final Logger log = LoggerFactory.getLogger(ResendMailTransport.class);

    private final RestClient restClient = RestClient.create();

    // campo e non costante: i test lo puntano a un server locale
    private String endpoint = "https://api.resend.com/emails";

    @Value("${app.resend.api-key:}")
    private String apiKey;

    @Value("${app.resend.from-email:}")
    private String fromEmail;

    @Override
    public String name() {
        return "resend";
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank() && fromEmail != null && !fromEmail.isBlank();
    }

    public boolean send(String to, String subject, String html) {
        return send(fromEmail, to, subject, html);
    }

    // from esplicito perché l'azione send_email dei workflow lo sovrascrive per singola azione
    // true se Resend ha accettato la richiesta (2xx)
    public boolean send(String from, String to, String subject, String html) {
        if (!isConfigured()) {
            log.debug("EmailService non configurato: invio a {} saltato", to);
            return false;
        }
        // senza fallback un from null farebbe esplodere Map.of, che non accetta valori null
        if (from == null || from.isBlank()) {
            from = fromEmail;
        }
        try {
            post(Map.of("from", from, "to", to, "subject", subject, "html", html));
            return true;
        } catch (Exception e) {
            log.warn("Invio email a {} fallito: {}", to, e.getMessage());
            return false;
        }
    }

    @Override
    public void sendMessage(Outgoing m) {
        if (!isConfigured()) {
            throw new IllegalStateException("Resend non configurato");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", fromEmail);
        body.put("to", m.to());
        body.put("subject", m.subject());
        body.put("html", m.html());
        if (m.text() != null) {
            body.put("text", m.text());
        }
        Map<String, String> headers = new LinkedHashMap<>();
        m.headers().forEach((name, value) -> {
            // un a capo aprirebbe un header in più
            String safeName = name.replaceAll("[^A-Za-z0-9-]", "");
            if (!safeName.isEmpty() && value != null) {
                headers.put(safeName, value.replaceAll("[\\r\\n]+", " "));
            }
        });
        if (!headers.isEmpty()) {
            body.put("headers", headers);
        }
        post(body);
    }

    // lancia con il motivo dato da Resend; la chiave non deve finire nei log né sul destinatario
    private void post(Map<String, ?> body) {
        String refusal = restClient.post()
                .uri(endpoint)
                .header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange((req, resp) -> {
                    if (resp.getStatusCode().is2xxSuccessful()) {
                        return "";
                    }
                    String reason = new String(resp.getBody().readAllBytes(), StandardCharsets.UTF_8)
                            .replace(apiKey, "***");
                    return "Resend ha risposto " + resp.getStatusCode().value() + ": "
                            + reason.substring(0, Math.min(reason.length(), 500));
                });
        if (!refusal.isEmpty()) {
            throw new IllegalStateException(refusal);
        }
    }

}
