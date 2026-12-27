package app.crm.config;

import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

// il server web risponde già mentre migrazioni e seeder stanno ancora girando: fino ad allora /api dice di riprovare,
// così nessuno lavora su dati aggiornati a metà
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class StartupGate extends OncePerRequestFilter {

    private static final String CODE = "STARTING_UP";

    private final Messages messages;
    private final ObjectMapper objectMapper;

    private volatile boolean ready;

    @EventListener(ApplicationReadyEvent.class)
    public void open() {
        ready = true;
    }

    // la guardano anche i lavori a orario: Spring li fa partire prima che migrazioni e seeder abbiano finito
    public boolean isReady() {
        return ready;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return ready || !request.getRequestURI().startsWith(request.getContextPath() + "/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // la preferenza dell'utente starebbe in una tabella che forse si sta aggiornando: qui conta solo l'intestazione
        String language = Objects.requireNonNullElse(RequestLanguage.fromHeader(request), RequestLanguage.DEFAULT);
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, "5");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), Map.of(
                "timestamp", Instant.now().toString(),
                "status", HttpStatus.SERVICE_UNAVAILABLE.value(),
                "code", CODE,
                "message", messages.text(CODE, Map.of(), language)));
    }
}
