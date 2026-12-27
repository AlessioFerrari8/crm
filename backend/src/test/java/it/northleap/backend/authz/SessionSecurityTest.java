package it.northleap.backend.authz;

import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.User;
import it.northleap.backend.security.AuthCookieService;
import it.northleap.backend.services.MfaService;
import it.northleap.backend.services.SecretCipher;
import it.northleap.backend.services.TotpService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Audit 13 e 14: quando una sessione deve finire, finisce subito e davvero. */
class SessionSecurityTest extends AbstractSessionTest {

    @Autowired private MfaService mfaService;
    @Autowired private TotpService totpService;
    @Autowired private SecretCipher secretCipher;
    @Autowired private JdbcTemplate jdbc;
    @Value("${app.jwt.jwt_access_secret}") private String accessSecret;

    @Test
    void deactivatingAUserEndsTheirSessions() throws Exception {
        for (boolean viaPatch : new boolean[]{true, false}) {
            User target = user(role(rw("contact", PermScope.ALL)));
            Browser b = login(target);
            assertEquals(200, read(b));

            if (viaPatch) adminDoes(patch("/api/users/{id}", target.getId()), "{\"isActive\":false}");
            else adminDoes(delete("/api/users/{id}", target.getId()), "");
            assertEquals(401, read(b));
            assertEquals(401, refresh(b).getStatus());

            // riattivato: deve rifare l'accesso, i token di prima restano morti
            adminDoes(patch("/api/users/{id}", target.getId()), "{\"isActive\":true}");
            assertEquals(401, read(b));
            assertEquals(401, refresh(b).getStatus());
            assertEquals(200, read(login(target)));
        }
    }

    @Test
    void passwordResetAndRoleChangeKillTheAccessTokens() throws Exception {
        Browser b = login(worker);
        adminDoes(patch("/api/users/{id}", worker.getId()), "{\"roleKeys\":[\"manager\"]}");
        assertEquals(401, read(b));
        // cambio di ruolo: la sessione resta, basta un rinnovo
        b = browser(refresh(b));
        assertEquals(200, read(b));

        adminDoes(patch("/api/users/{id}/password", worker.getId()), "{\"password\":\"Nuova123!\"}");
        assertEquals(401, read(b));
        assertEquals(401, refresh(b).getStatus());
    }

    @Test
    void renamingAUserDoesNotTouchTheirSession() throws Exception {
        Browser b = login(worker);
        adminDoes(patch("/api/users/{id}", worker.getId()), "{\"name\":\"Nome nuovo\"}");
        assertEquals(200, read(b));
    }

    @Test
    void changingYourPasswordKeepsThisBrowserAndClosesTheOthers() throws Exception {
        Browser here = login(worker);
        Browser elsewhere = login(worker);

        MockHttpServletResponse changed = send(patch("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"%s\",\"newPassword\":\"Nuova123!\"}".formatted(PASSWORD)), here.access(), here.refresh());
        assertEquals(204, changed.getStatus());

        Browser renewed = browser(changed);
        assertEquals(200, read(renewed));
        assertEquals(200, refresh(renewed).getStatus());
        for (Browser old : List.of(here, elsewhere)) {
            assertEquals(401, read(old));
            assertEquals(401, refresh(old).getStatus());
        }
    }

    @Test
    void tokensBornBeforeTheUpgradeWorkUntilSomethingChanges() throws Exception {
        // com'erano i token prima: nessuna versione dentro
        String old = Jwts.builder().subject(worker.getEmail()).issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(accessSecret)), Jwts.SIG.HS256).compact();
        Browser b = new Browser(new Cookie(AuthCookieService.ACCESS_COOKIE_NAME, old), null);

        assertEquals(200, read(b));
        adminDoes(patch("/api/users/{id}", worker.getId()), "{\"roleKeys\":[\"manager\"]}");
        assertEquals(401, read(b));
    }

    @Test
    void anMfaChallengeDiesWithTheAccountItWasBornFor() throws Exception {
        mfaService.setup(worker.getId());
        byte[] secret = secretCipher.decryptBytes(users.findById(worker.getId()).orElseThrow().getMfaSecret());
        long now = Instant.now().getEpochSecond() / 30;
        mfaService.activate(worker.getId(), code(secret, now - 1));

        // password cambiata fra i due passi: la sfida vecchia non vale più
        String challenge = challenge(PASSWORD);
        adminDoes(patch("/api/users/{id}/password", worker.getId()), "{\"password\":\"Nuova123!\"}");
        assertEquals(400, verify(challenge, code(secret, now)).getStatus());

        // disattivato fra i due passi
        challenge = challenge("Nuova123!");
        jdbc.update("update users set is_active = false where id = ?", worker.getId());
        assertEquals(400, verify(challenge, code(secret, now)).getStatus());

        // secondo fattore spento fra i due passi: prima era un 500
        jdbc.update("update users set is_active = true where id = ?", worker.getId());
        challenge = challenge("Nuova123!");
        jdbc.update("update users set mfa_enabled = false, mfa_secret = null where id = ?", worker.getId());
        assertEquals(400, verify(challenge, code(secret, now)).getStatus());
    }

    private String code(byte[] secret, long counter) {
        return "%06d".formatted(totpService.codeAt(secret, counter));
    }

    private String challenge(String password) throws Exception {
        return JsonPath.read(send(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(worker.getEmail(), password))).getContentAsString(), "$.mfaToken");
    }

    private MockHttpServletResponse verify(String challenge, String code) throws Exception {
        return send(post("/api/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
                .content("{\"mfaToken\":\"%s\",\"code\":\"%s\"}".formatted(challenge, code)));
    }
}
