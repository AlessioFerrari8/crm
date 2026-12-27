package app.crm.config;

import app.crm.AbstractWebTest;
import app.crm.security.AuthCookieService;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Il contesto dei test non imposta né COOKIE_SECURE né SWAGGER_ENABLED: quello che si vede qui è un'installazione in cui
// nessuno ha toccato niente
class SecureDefaultsTest extends AbstractWebTest {

    @Autowired private AuthCookieService cookies;
    @Autowired private CookieCsrfTokenRepository csrfTokens;

    @Test
    void i_cookie_viaggiano_solo_in_https() {
        assertThat(cookies.accessTokenCookie("x").isSecure()).isTrue();
        assertThat(cookies.refreshTokenCookie("x").isSecure()).isTrue();
        // non da una richiesta: csrf() negli altri test sostituisce il repository del filtro, e il contesto è lo stesso
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        assertThat(response.getCookie("XSRF-TOKEN").getSecure()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/swagger-ui/index.html", "/swagger-ui.html", "/v3/api-docs", "/v3/api-docs/swagger-config"})
    void swagger_e_spento(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isNotFound());
    }

    // autentica il cookie, non la chiave: bastava aggiungere un X-Api-Key qualsiasi per saltare il controllo
    @ParameterizedTest
    @ValueSource(strings = {"access_token", "refresh_token", "portal_access_token"})
    void con_un_cookie_di_sessione_la_chiave_non_salta_il_csrf(String name) throws Exception {
        mvc.perform(post("/api/objects").header("X-Api-Key", "qualsiasi").cookie(new Cookie(name, "x"))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
    }

    @Test
    void un_programma_con_la_sola_chiave_non_ha_bisogno_del_token() throws Exception {
        mvc.perform(post("/api/objects").header("X-Api-Key", "inesistente")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    // quando una scheda si chiude, Tomcat ripassa dal filtro senza più l'utente: non è un accesso da negare
    @Test
    void la_fine_di_una_risposta_asincrona_non_chiede_l_accesso() throws Exception {
        mvc.perform(get("/api/inesistente")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/inesistente").with(request -> {
            request.setDispatcherType(DispatcherType.ASYNC);
            return request;
        })).andExpect(status().isNotFound());
    }
}
