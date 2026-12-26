package it.northleap.backend.calendar;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleCalendarClientTest {

    private final GoogleCalendarClient client = new GoogleCalendarClient();
    private MockRestServiceServer google;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        google = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(client, "http", builder.build());
        ReflectionTestUtils.setField(client, "clientId", "client-id");
        ReflectionTestUtils.setField(client, "clientSecret", "client-secret");
        ReflectionTestUtils.setField(client, "redirectUri", "https://crm.example.test/api/calendar/google/callback");
    }

    // senza access_type=offline Google non restituisce il refresh token, e callback() rifiuta sempre il collegamento
    @Test
    void chiede_l_accesso_offline() {
        var query = UriComponentsBuilder.fromUriString(client.authorizeUrl("stato")).build().getQueryParams();

        assertThat(query.getFirst("access_type")).isEqualTo("offline");
        assertThat(query.getFirst("prompt")).isEqualTo("consent");
        assertThat(query.getFirst("state")).isEqualTo("stato");
    }

    // un token nella query string finisce nei log di ogni proxy in mezzo
    @Test
    void la_revoca_manda_il_token_nel_corpo() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("token", "refresh/segreto+1");
        google.expect(requestTo("https://oauth2.googleapis.com/revoke"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formData(form))
                .andRespond(withSuccess());

        client.revoke("refresh/segreto+1");

        google.verify();
    }
}
