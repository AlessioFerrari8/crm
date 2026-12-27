package it.northleap.backend.authz;

import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.User;
import it.northleap.backend.security.AuthCookieService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Per i test che fanno accesso davvero: un amministratore, un dipendente e i cookie dei loro browser. */
abstract class AbstractSessionTest extends AbstractAuthzTest {

    protected User admin;
    protected User worker;

    /** I cookie di un browser che ha fatto accesso. */
    protected record Browser(Cookie access, Cookie refresh) { }

    @BeforeEach
    void people() {
        admin = user(systemRole("owner"));
        worker = user(role(rw("contact", PermScope.ALL)));
    }

    /** Da dove arrivano le richieste; null = da un posto diverso ogni volta. */
    protected String address;

    protected MockHttpServletResponse send(MockHttpServletRequestBuilder request, Cookie... cookies) throws Exception {
        return mvc.perform(request.with(raw -> {
            if (cookies.length > 0) raw.setCookies(cookies);
            var sent = anonymous().postProcessRequest(raw);
            if (address != null) sent.setRemoteAddr(address);
            return sent;
        })).andReturn().getResponse();
    }

    protected static Browser browser(MockHttpServletResponse response) {
        assertNotNull(response.getCookie(AuthCookieService.ACCESS_COOKIE_NAME), "manca il cookie di accesso: " + response.getStatus());
        return new Browser(response.getCookie(AuthCookieService.ACCESS_COOKIE_NAME), response.getCookie(AuthCookieService.REFRESH_COOKIE_NAME));
    }

    protected Browser login(User user) throws Exception {
        return browser(send(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), PASSWORD))));
    }

    protected int read(Browser b) throws Exception {
        return send(get("/api/records/contact"), b.access()).getStatus();
    }

    protected MockHttpServletResponse refresh(Browser b) throws Exception {
        return send(post("/api/auth/refresh"), b.refresh());
    }

    protected void adminDoes(MockHttpServletRequestBuilder request, String json) throws Exception {
        mvc.perform(request.with(as(admin)).contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isNoContent());
    }
}
