package it.northleap.backend.authz;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import it.northleap.backend.entities.ApiKey;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.User;
import it.northleap.backend.portal.PortalTokenService;
import it.northleap.backend.security.AuthCookieService;
import it.northleap.backend.services.HashUtil;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.Date;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 401 = non hai fatto accesso (o il token manca, è scaduto, è revocato); 403 = hai fatto accesso ma non puoi. Il
 * frontend rinnova la sessione solo sul 401: uno scambio fra i due butta fuori chi ha solo premuto il bottone sbagliato.
 */
class StatusCodeTest extends AbstractAuthzTest {

    private static final String RECORDS = "/api/records/contact";

    @Value("${app.jwt.jwt_access_secret}") private String accessSecret;

    private RequestPostProcessor cookie(String name, String value) {
        return request -> {
            request.setCookies(new Cookie(name, value));
            return anonymous().postProcessRequest(request);
        };
    }

    // stessa forma per tutti gli errori: {timestamp, status, message}
    private void expect(int code, MockHttpServletRequestBuilder request, RequestPostProcessor who) throws Exception {
        ResultActions result = mvc.perform(request.with(who));
        result.andExpect(status().is(code))
                .andExpect(jsonPath("$.status").value(code))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.message", not(emptyOrNullString())));
    }

    private String accessToken(User user) {
        return jwtService.generateAccessToken(new it.northleap.backend.security.UserPrincipal(user));
    }

    @Test
    void withoutCredentialsIs401() throws Exception {
        expect(401, get(RECORDS), anonymous());
        expect(401, post(RECORDS).contentType(MediaType.APPLICATION_JSON).content("{\"data\":{}}"), anonymous());
        expect(401, get("/api/auth/me"), anonymous());
        expect(401, post("/api/auth/refresh"), anonymous());
    }

    @Test
    void expiredOrBrokenTokenIs401() throws Exception {
        User user = user(role(ro("contact", PermScope.ALL)));
        String expired = Jwts.builder().subject(user.getEmail())
                .issuedAt(Date.from(Instant.now().minusSeconds(3600))).expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(accessSecret)), Jwts.SIG.HS256).compact();

        expect(401, get(RECORDS), cookie(AuthCookieService.ACCESS_COOKIE_NAME, expired));
        expect(401, get(RECORDS), cookie(AuthCookieService.ACCESS_COOKIE_NAME, "non.un.token"));
        expect(401, get(RECORDS), cookie(AuthCookieService.ACCESS_COOKIE_NAME, jwtService.generateMfaToken(user)));
    }

    @Test
    void tokenOfADeletedOrDisabledUserIs401() throws Exception {
        User deleted = users.save(newUser());
        RequestPostProcessor asDeleted = cookie(AuthCookieService.ACCESS_COOKIE_NAME, accessToken(deleted));
        users.delete(deleted);
        expect(401, get(RECORDS), asDeleted);

        User disabled = user(role(ro("contact", PermScope.ALL)));
        RequestPostProcessor asDisabled = cookie(AuthCookieService.ACCESS_COOKIE_NAME, accessToken(disabled));
        mvc.perform(get(RECORDS).with(asDisabled)).andExpect(status().isOk());
        disabled = users.findById(disabled.getId()).orElseThrow();
        disabled.setActive(false);
        users.save(disabled);
        expect(401, get(RECORDS), asDisabled);
    }

    // "utente disattivato" lo leggeva solo chi aveva già indovinato la password: era la conferma che cercava
    @Test
    void aDisabledAccountAnswersLikeAWrongPassword() throws Exception {
        User disabled = user(systemRole("member"));
        disabled.setActive(false);
        users.save(disabled);

        String login = "{\"email\":\"%s\",\"password\":\"%s\"}";
        for (String body : new String[]{login.formatted(disabled.getEmail(), PASSWORD), login.formatted(disabled.getEmail(), "sbagliata"),
                login.formatted("nessuno@test.com", PASSWORD)}) {
            mvc.perform(post("/api/auth/login").with(anonymous()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid credentials"));
        }
    }

    private User newUser() {
        User user = new User();
        user.setEmail("u" + java.util.UUID.randomUUID().toString().replace("-", "") + "@test.com");
        user.setName("Utente di prova");
        user.setPasswordHash("x");
        return user;
    }

    @Test
    void signedInButNotAllowedIs403() throws Exception {
        expect(403, get("/api/users"), as(user(systemRole("member"))));
        expect(403, get(RECORDS), as(user(role(ro("company", PermScope.ALL)))));
        expect(403, get("/api/users"), withKey(apiKey(role(ro("contact", PermScope.ALL)))));
    }

    @Test
    void missingCsrfTokenStays403() throws Exception {
        String token = accessToken(user(role(rw("contact", PermScope.ALL))));
        expect(403, post(RECORDS).contentType(MediaType.APPLICATION_JSON).content("{\"data\":{}}"), request -> {
            request.setCookies(new Cookie(AuthCookieService.ACCESS_COOKIE_NAME, token));
            return request;
        });
        // anche su /api/mcp: con il cookie di sessione la richiesta può venire da un'altra pagina
        expect(403, post("/api/mcp").contentType(MediaType.APPLICATION_JSON).content("{}"), request -> {
            request.setCookies(new Cookie(AuthCookieService.ACCESS_COOKIE_NAME, token));
            return request;
        });
    }

    @Test
    void unusableApiKeyIs401OnRestAndMcp() throws Exception {
        String ping = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";
        String revoked = apiKey(role(ro("contact", PermScope.ALL)));
        ApiKey row = apiKeys.findByKeyHash(HashUtil.sha256Hex(revoked)).orElseThrow();
        row.setRevokedAt(Instant.now());
        apiKeys.save(row);
        String expired = apiKey(role(ro("contact", PermScope.ALL)));
        row = apiKeys.findByKeyHash(HashUtil.sha256Hex(expired)).orElseThrow();
        row.setExpiresAt(Instant.now().minusSeconds(60));
        apiKeys.save(row);

        for (String key : new String[]{"nl_inventata", revoked, expired}) {
            expect(401, get(RECORDS), withKey(key));
            expect(401, post("/api/mcp").contentType(MediaType.APPLICATION_JSON).content(ping), withKey(key));
        }
        // un client MCP senza chiave, com'è davvero: niente cookie e niente token CSRF
        expect(401, post("/api/mcp").contentType(MediaType.APPLICATION_JSON).content(ping), request -> request);
    }

    @Test
    void portalWithoutAUsableTokenIs401() throws Exception {
        expect(401, get("/api/portal/tickets"), anonymous());
        expect(401, get("/api/portal/tickets"), cookie(PortalTokenService.COOKIE, "non.un.token"));
        // un token interno non apre il portale
        expect(401, get("/api/portal/tickets"), cookie(PortalTokenService.COOKIE, accessToken(user(systemRole("owner")))));
    }

    @Test
    void anApiKeyOnAPersonalEndpointIsARejectedRequestAndNotACrash() throws Exception {
        String key = apiKey(systemRole("owner"));
        expect(400, get("/api/auth/me"), withKey(key));
        expect(400, post("/api/auth/mfa/setup"), withKey(key));
        expect(400, post("/api/auth/mfa/activate").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\"}"), withKey(key));
        expect(400, delete("/api/auth/mfa").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"x\"}"), withKey(key));
    }
}
