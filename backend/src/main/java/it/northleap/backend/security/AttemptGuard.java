package it.northleap.backend.security;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

// Freno per account, accanto a quello per indirizzo di RateLimitFilter: chi prova da mille IP diversi si ferma qui.
// In memoria come RateLimiter, quindi vale per una sola istanza e un riavvio lo azzera. Conta anche le email che non
// esistono, così il blocco non dice se un account c'è
@Component
public class AttemptGuard {

    private static final int MAX_FAILURES = 5;
    // somma di tutti gli indirizzi, per l'accesso: larga, altrimenti chi conosce un'email chiude fuori chi la usa
    private static final int MAX_FAILURES_ANYWHERE = 50;
    private static final Duration LOCK = Duration.ofMinutes(15);
    // tetto alla memoria: chi inventa email a raffica fa uscire le più vecchie, non cresce la mappa
    private static final int MAX_KEYS = 10_000;

    private record Attempts(int count, Instant expiresAt) { }

    private final Map<String, Attempts> attempts = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Attempts> eldest) {
            return size() > MAX_KEYS;
        }
    };

    // le chiavi stanno qui e non in chi chiama: chi sblocca deve usare le stesse di chi blocca
    public static String login(String email) {
        return "login:" + email.trim().toLowerCase(Locale.ROOT);
    }

    public static String portalLogin(String email) {
        return "portal:" + email.trim().toLowerCase(Locale.ROOT);
    }

    public static String secondFactor(Object userId) {
        return "mfa:" + userId;
    }

    public static String currentPassword(Object userId) {
        return "password:" + userId;
    }

    // si conta prima di controllare, non dopo: cento tentativi in parallelo passerebbero tutti prima che il primo errore
    // venga scritto. Durante il blocco non si conta più, quindi chi insiste non lo allunga
    public synchronized void attempt(String key) {
        assertUnder(key, MAX_FAILURES);
        count(key);
    }

    // per una porta aperta a tutti: pochi errori da ogni indirizzo, molti di più in totale. Chi è già fermo qui non pesa sul
    // totale, quindi da un indirizzo solo non si blocca l'account agli altri
    public synchronized void attempt(String key, String client) {
        assertUnder(from(key, client), MAX_FAILURES);
        assertUnder(key, MAX_FAILURES_ANYWHERE);
        count(from(key, client));
        count(key);
    }

    private static String from(String key, String client) {
        return key + "|" + client;
    }

    private int soFar(String key) {
        Attempts soFar = attempts.get(key);
        return soFar == null || soFar.expiresAt().isBefore(Instant.now()) ? 0 : soFar.count();
    }

    private void assertUnder(String key, int max) {
        if (soFar(key) >= max) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Troppi tentativi, riprova tra qualche minuto");
        }
    }

    private void count(String key) {
        attempts.put(key, new Attempts(soFar(key) + 1, Instant.now().plus(LOCK)));
    }

    // tentativo riuscito: gli errori di prima erano di chi ha diritto di entrare
    public synchronized void clear(String key, String client) {
        attempts.remove(from(key, client));
        attempts.remove(key);
    }

    // da qualunque indirizzo
    public synchronized void clear(String key) {
        attempts.keySet().removeIf(k -> k.equals(key) || k.startsWith(key + "|"));
    }
}
