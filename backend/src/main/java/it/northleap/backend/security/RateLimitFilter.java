package it.northleap.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;
import java.util.List;

// Applica RateLimiter agli endpoint più esposti a brute-force/spam: dove si indovina una password o un codice, e dove
// un anonimo scrive qualcosa. Il cambio password e lo spegnimento dell'MFA sono autenticati, ma senza limite una
// sessione rubata può forzare la password attuale a tentativi.
// Non qui: onboarding (si auto-blocca dopo il primo uso), status (sola lettura), webhook
// generico inbound (già protetto dalla verifica HMAC).
@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    // metodo e percorso; se finisce con la barra vale per tutto quello che sta sotto
    private static final List<String> LIMITED = List.of(
            "POST /api/auth/login", "POST /api/auth/refresh", "POST /api/users/accept-invite",
            // registrazione pubblica: crea utenti (e fa lavorare bcrypt) a chiunque, quindi limitata
            "POST /api/auth/register",
            // verifica e rinvio: il rinvio fa partire una mail vera, il token è lungo ma non si regala il brute force
            "POST /api/auth/verify-email", "POST /api/auth/resend-verification",
            "POST /api/integrations/calcom/webhook",
            // sei cifre senza limite di tentativi sono un milione di possibilità probabili in pochi
            // minuti: senza questa riga il secondo fattore è decorativo
            "POST /api/auth/mfa/verify",
            "PATCH /api/auth/password", "DELETE /api/auth/mfa",
            // il bersaglio più ovvio del sistema: una pagina di login aperta a persone esterne
            "POST /api/portal/auth/login", "POST /api/portal/auth/accept-invite", "POST /api/portal/auth/password",
            "POST /api/public/forms/", "POST /api/public/nps/", "POST /api/public/quote/"
    );

    private final RateLimiter rateLimiter;

    // il resto di /api/public: pixel, link e disiscrizioni delle campagne, preventivi e sondaggi aperti dal cliente. Limite
    // più largo, perché dietro un ufficio o il proxy immagini di Gmail molte persone hanno lo stesso indirizzo
    private final RateLimiter publicRateLimiter = new RateLimiter(120, 60);

    private boolean isAllowed(HttpServletRequest request) {
        String route = request.getMethod() + " " + request.getServletPath();
        for (String limited : LIMITED) {
            // nella chiave va la rotta dell'elenco, non il percorso: con il token nel percorso ogni token avrebbe il suo
            // contatore, e provarne mille non costerebbe niente
            if (limited.endsWith("/") ? route.startsWith(limited) : route.equals(limited)) {
                return rateLimiter.allow(limited + ":" + client(request));
            }
        }
        return !request.getServletPath().startsWith("/api/public/") || publicRateLimiter.allow(client(request));
    }

    // chi ha una connessione IPv6 ha 2^64 indirizzi, e con uno nuovo a ogni richiesta il limite non scatterebbe mai: si
    // conta la rete, cioè i primi 64 bit
    private static String client(HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        if (!ip.contains(":")) return ip;
        try {
            byte[] address = InetAddress.getByName(ip).getAddress(); // con i due punti è un indirizzo, niente DNS
            return HexFormat.of().formatHex(address, 0, Math.min(8, address.length));
        } catch (UnknownHostException e) {
            return ip;
        }
    }

    @Override
    protected void doFilterInternal(
            @NotNull HttpServletRequest request,
            @NotNull HttpServletResponse response,
            @NotNull FilterChain filterChain
    ) throws ServletException, IOException {
        if (!isAllowed(request)) {
            // 429: non presente tra le costanti SC_* di HttpServletResponse (mai aggiunta
            // all'API servlet), valore letterale RFC 6585
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"status\":429,\"message\":\"Troppe richieste, riprova più tardi\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
