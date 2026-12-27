package it.northleap.backend.authz;

import com.jayway.jsonpath.JsonPath;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import it.northleap.backend.portal.PortalUser;
import it.northleap.backend.portal.PortalUserRepository;
import it.northleap.backend.security.AttemptGuard;
import it.northleap.backend.services.MfaService;
import it.northleap.backend.services.SecretCipher;
import it.northleap.backend.services.TotpService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Audit 15: il limite per indirizzo non ferma chi prova da mille indirizzi. Dove address non è scelto ogni richiesta arriva
 * da un IP diverso, quindi a fermarla può essere solo il freno per account.
 */
class AttemptLockTest extends AbstractSessionTest {

    private static final int ALLOWED = 5;

    @Autowired private MfaService mfaService;
    @Autowired private TotpService totpService;
    @Autowired private SecretCipher secretCipher;
    @Autowired private PortalUserRepository portalUsers;

    private MockHttpServletResponse json(MockHttpServletRequestBuilder request, String body, jakarta.servlet.http.Cookie... cookies) throws Exception {
        return send(request.contentType(MediaType.APPLICATION_JSON).content(body), cookies);
    }

    private int tryLogin(String email, String password) throws Exception {
        return json(post("/api/auth/login"), "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)).getStatus();
    }

    private static final AtomicInteger PLACE = new AtomicInteger();

    private void somewhere() {
        address = "192.0.2." + PLACE.incrementAndGet();
    }

    // bastava conoscere l'email del titolare per tenerlo fuori: cinque errori ogni quarto d'ora
    @Test
    void mistakesFromElsewhereDoNotLockTheOwnerOut() throws Exception {
        somewhere();
        for (int i = 0; i < ALLOWED; i++) assertEquals(401, tryLogin(worker.getEmail(), "sbagliata"));
        assertEquals(429, tryLogin(worker.getEmail(), PASSWORD));

        somewhere();
        assertEquals(200, tryLogin(worker.getEmail(), PASSWORD));
    }

    @Test
    void manyAddressesTogetherAreStillStopped() {
        AttemptGuard guard = new AttemptGuard();
        for (int i = 0; i < 50; i++) guard.attempt("login:a@test.com", "10.0.0." + i);
        assertThrows(ResponseStatusException.class, () -> guard.attempt("login:a@test.com", "10.0.1.1"));

        guard.clear("login:a@test.com");
        guard.attempt("login:a@test.com", "10.0.0.1");
    }

    @Test
    void fiveWrongPasswordsLockTheAccountForAWhile() throws Exception {
        somewhere();
        User bystander = user(systemRole("member"));
        for (int i = 0; i < ALLOWED; i++) assertEquals(401, tryLogin(worker.getEmail(), "sbagliata"));

        // anche con la password giusta, e anche scrivendo l'email in un altro modo
        MockHttpServletResponse locked = json(post("/api/auth/login"),
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(worker.getEmail().toUpperCase(), PASSWORD));
        assertEquals(429, locked.getStatus());
        assertEquals(429, JsonPath.<Integer>read(locked.getContentAsString(), "$.status"));
        assertEquals(200, tryLogin(bystander.getEmail(), PASSWORD));

        // l'amministratore che cambia la password a chi è rimasto fuori lo fa anche rientrare
        adminDoes(patch("/api/users/{id}/password", worker.getId()), "{\"password\":\"Nuova123!\"}");
        assertEquals(200, tryLogin(worker.getEmail(), "Nuova123!"));
    }

    @Test
    void anUnknownEmailIsLockedLikeARealOne() throws Exception {
        somewhere();
        String nobody = "n" + UUID.randomUUID().toString().replace("-", "") + "@test.com";
        for (int i = 0; i < ALLOWED; i++) assertEquals(401, tryLogin(nobody, "sbagliata"));
        assertEquals(429, tryLogin(nobody, "sbagliata"));
    }

    @Test
    void aGoodLoginClearsThePreviousMistakes() throws Exception {
        somewhere();
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < ALLOWED - 1; i++) assertEquals(401, tryLogin(worker.getEmail(), "sbagliata"));
            assertEquals(200, tryLogin(worker.getEmail(), PASSWORD));
        }
    }

    // si conta prima di controllare la password: venti richieste insieme non valgono venti tentativi
    @Test
    void parallelAttemptsAreCountedToo() throws Exception {
        somewhere();
        int checked = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Future<Integer>> answers = new ArrayList<>();
            for (int i = 0; i < 20; i++) answers.add(pool.submit(() -> tryLogin(worker.getEmail(), "sbagliata")));
            for (Future<Integer> a : answers) if (a.get() == 401) checked++;
        }
        assertEquals(ALLOWED, checked);
    }

    @Test
    void theSecondFactorHasItsOwnCount() throws Exception {
        mfaService.setup(worker.getId());
        byte[] secret = secretCipher.decryptBytes(users.findById(worker.getId()).orElseThrow().getMfaSecret());
        long now = Instant.now().getEpochSecond() / 30;
        mfaService.activate(worker.getId(), code(secret, now - 1));

        // rifare la password fra un codice e l'altro non azzera il conto dei codici
        for (int i = 0; i < ALLOWED; i++) assertEquals(400, verify(challenge(), "\"code\":\"abcdef\""));
        assertEquals(429, verify(challenge(), "\"code\":\"" + code(secret, now) + "\""));
        assertEquals(429, verify(challenge(), "\"recoveryCode\":\"0000000000\""));
    }

    private String code(byte[] secret, long counter) {
        return "%06d".formatted(totpService.codeAt(secret, counter));
    }

    private String challenge() throws Exception {
        return JsonPath.read(json(post("/api/auth/login"), "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(worker.getEmail(), PASSWORD))
                .getContentAsString(), "$.mfaToken");
    }

    private int verify(String challenge, String factor) throws Exception {
        return json(post("/api/auth/mfa/verify"), "{\"mfaToken\":\"%s\",%s}".formatted(challenge, factor)).getStatus();
    }

    // chi ha rubato una sessione non deve poter indovinare la password attuale, né da qui né spegnendo il secondo fattore
    @Test
    void theCurrentPasswordCannotBeGuessedFromAnOpenSession() throws Exception {
        Browser b = login(worker);
        for (int i = 0; i < ALLOWED; i++) {
            int status = i % 2 == 0
                    ? json(delete("/api/auth/mfa"), "{\"password\":\"sbagliata\"}", b.access()).getStatus()
                    : json(patch("/api/auth/password"), "{\"currentPassword\":\"sbagliata\",\"newPassword\":\"Nuova123!\"}", b.access()).getStatus();
            assertEquals(400, status);
        }
        assertEquals(429, json(delete("/api/auth/mfa"), "{\"password\":\"%s\"}".formatted(PASSWORD), b.access()).getStatus());
        assertEquals(429, json(patch("/api/auth/password"),
                "{\"currentPassword\":\"%s\",\"newPassword\":\"Nuova123!\"}".formatted(PASSWORD), b.access()).getStatus());
        // ma chi conosce la password può sempre rientrare: i due conti sono separati
        assertEquals(200, tryLogin(worker.getEmail(), PASSWORD));
    }

    @Test
    void thePortalLoginIsLockedToo() throws Exception {
        somewhere();
        Record contact = record("contact", null, "firstName", "Ada", "type", "private");
        PortalUser customer = new PortalUser();
        customer.setEmail("c" + UUID.randomUUID().toString().replace("-", "") + "@cliente.com");
        customer.setContactRecordId(contact.getId());
        customer.setPasswordHash(passwordEncoder.encode(PASSWORD));
        portalUsers.save(customer);

        String body = "{\"email\":\"%s\",\"password\":\"%s\"}";
        for (int i = 0; i < ALLOWED; i++) {
            assertEquals(401, json(post("/api/portal/auth/login"), body.formatted(customer.getEmail(), "sbagliata")).getStatus());
        }
        assertEquals(429, json(post("/api/portal/auth/login"), body.formatted(customer.getEmail(), PASSWORD)).getStatus());
        // stessa email, due porte diverse: il blocco di una non chiude l'altra
        assertEquals(401, tryLogin(customer.getEmail(), "sbagliata"));
    }
}
