package it.northleap.backend.config;

import it.northleap.backend.AbstractWebTest;
import it.northleap.backend.security.AuthCookieService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Il contesto dei test non imposta né COOKIE_SECURE né SWAGGER_ENABLED: quello che si vede qui è un'installazione in cui
// nessuno ha toccato niente
class SecureDefaultsTest extends AbstractWebTest {

    @Autowired private AuthCookieService cookies;

    @Test
    void i_cookie_viaggiano_solo_in_https() throws Exception {
        assertThat(cookies.accessTokenCookie("x").isSecure()).isTrue();
        assertThat(cookies.refreshTokenCookie("x").isSecure()).isTrue();
        mvc.perform(get("/api/auth/status")).andExpect(status().isOk()).andExpect(cookie().secure("XSRF-TOKEN", true));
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
}
