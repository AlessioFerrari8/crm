package it.northleap.backend.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    private final RateLimitFilter filter = new RateLimitFilter(new RateLimiter(10, 60));

    private int status(String method, String path, String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try {
            filter.doFilter(request, response, new MockFilterChain());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return response.getStatus();
    }

    // quante richieste passano prima del primo 429
    private int allowed(int max, IntFunction<Integer> call) {
        for (int i = 0; i < max; i++) if (call.apply(i) == 429) return i;
        return max;
    }

    // il token sta nel percorso: con il percorso intero nella chiave, provarne mille costava mille contatori nuovi
    @ParameterizedTest
    @CsvSource({"/api/public/quote/%s/accept", "/api/public/nps/%s", "/api/public/forms/%s"})
    void i_tentativi_su_token_diversi_si_sommano(String path) {
        assertThat(allowed(50, i -> status("POST", path.formatted("token" + i), "203.0.113.7"))).isEqualTo(10);
    }

    @ParameterizedTest
    @CsvSource({"POST,/api/auth/login", "PATCH,/api/auth/password", "DELETE,/api/auth/mfa", "POST,/api/portal/auth/login",
            "POST,/api/portal/auth/password"})
    void le_password_si_provano_dieci_volte_al_minuto(String method, String path) {
        assertThat(allowed(50, i -> status(method, path, "203.0.113.7"))).isEqualTo(10);
        assertThat(status(method, path, "203.0.113.8")).isEqualTo(200);
    }

    // pixel, link e disiscrizioni arrivano a gruppi dallo stesso indirizzo (un ufficio, il proxy immagini di Gmail): limite più largo
    @ParameterizedTest
    @CsvSource({"GET,/api/public/c/%s/o.gif", "POST,/api/public/c/%s/unsubscribe", "GET,/api/public/quote/%s", "GET,/api/public/quote/%s/pdf",
            "GET,/api/public/nps/%s"})
    void le_pagine_pubbliche_hanno_un_limite_piu_largo(String method, String path) {
        assertThat(allowed(500, i -> status(method, path.formatted("token" + i), "203.0.113.7"))).isEqualTo(120);
    }

    @Test
    void le_altre_rotte_non_sono_limitate() {
        assertThat(allowed(500, i -> status("GET", "/api/auth/me", "203.0.113.7"))).isEqualTo(500);
    }

    // chi ha una connessione IPv6 ha 2^64 indirizzi: con uno diverso a ogni richiesta il limite non scatterebbe mai
    @Test
    void gli_indirizzi_della_stessa_rete_ipv6_contano_insieme() {
        assertThat(allowed(50, i -> status("POST", "/api/auth/login", "2001:db8:1:2::" + Integer.toHexString(i + 1)))).isEqualTo(10);
        assertThat(status("POST", "/api/auth/login", "2001:db8:1:3::1")).isEqualTo(200);
    }
}
