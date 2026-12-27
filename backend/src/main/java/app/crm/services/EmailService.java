package app.crm.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

// Invio email via Resend (stessa integrazione dell'azione send_email dei workflow, qui come
// service riusabile: email manuali dal record, notifiche via email). Se RESEND_API_KEY /
// RESEND_FROM_EMAIL non sono configurate, isConfigured()=false e chi chiama decide come degradare.
// Destinazione HTTP fissa (api.resend.com): nessuna superficie SSRF.
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final List<MailTransport> transports;
    private final OutboundGate outboundGate;

    @Value("${app.mail.provider:}")
    private String provider;

    public EmailService(List<MailTransport> transports, OutboundGate outboundGate) {
        this.transports = transports;
        this.outboundGate = outboundGate;
    }

    private MailTransport transport() {
        // con gli invii sospesi vale come posta non configurata: chi chiama sa già cosa fare
        if (provider == null || provider.isBlank() || !outboundGate.open()) return null;

        return transports.stream()
                .filter(t -> t.name().equalsIgnoreCase(provider))
                .findFirst()
                .orElseGet(() -> {
                    log.warn("app.mail.provider='{}' sconosciuto: email disattivate", provider);
                    return null;
                });
    }

    public boolean isConfigured() {
        MailTransport t = transport();
        return t != null && t.isConfigured();
    }

    public void sendMessage(MailTransport.Outgoing m) {
        MailTransport t = transport();
        if (t == null || !t.isConfigured()) throw new IllegalStateException("Invio email non configurato");
        t.sendMessage(m);
    }

    public boolean send(String to, String subject, String html) {
        return send(null, to, subject, html);
    }

    public boolean send(String from, String to, String subject, String html) {
        MailTransport t = transport();
        if (t == null || !t.isConfigured()) {
            log.debug("Nessun trasporto email configurato: invio a {} saltato", to);
            return false;
        }
        return t.send(from, to, subject, html);
    }



}
