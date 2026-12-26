package it.northleap.backend.controllers;

import it.northleap.backend.AbstractWebTest;
import it.northleap.backend.entities.NpsResponse;
import it.northleap.backend.entities.NpsSurvey;
import it.northleap.backend.repositories.NpsResponseRepository;
import it.northleap.backend.repositories.NpsSurveyRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// la rotta è stata "/api/publics/nps": il link nella mail dava 401 e nessuno poteva votare
class NpsControllerTest extends AbstractWebTest {

    @Autowired private NpsSurveyRepository surveys;
    @Autowired private NpsResponseRepository responses;

    private NpsSurvey survey;
    private NpsResponse invite;

    @BeforeEach
    void seed() {
        survey = new NpsSurvey();
        survey.setName("Dopo il ticket");
        survey.setQuestion("Ci consiglieresti?");
        survey.setActive(true);
        surveys.save(survey);
        invite = new NpsResponse();
        invite.setSurvey(survey);
        invite.setRecordId(UUID.randomUUID());
        invite.setToken("token-" + UUID.randomUUID());
        invite.setSentAt(Instant.now());
        responses.save(invite);
    }

    @AfterEach
    void cleanup() {
        responses.deleteById(invite.getId());
        surveys.deleteById(survey.getId());
    }

    @Test
    void il_cliente_vede_la_domanda_e_vota_senza_login_una_volta_sola() throws Exception {
        String url = "/api/public/nps/" + invite.getToken();
        String vote = "{\"score\":9,\"comment\":\"Tutto bene\"}";

        mvc.perform(get(url).with(from("198.51.100.10")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.question").value("Ci consiglieresti?"));
        mvc.perform(post(url).with(from("198.51.100.10")).contentType(MediaType.APPLICATION_JSON).content(vote))
                .andExpect(status().isNoContent());
        mvc.perform(post(url).with(from("198.51.100.10")).contentType(MediaType.APPLICATION_JSON).content(vote))
                .andExpect(status().isGone());

        assertThat(responses.findById(invite.getId()).orElseThrow().getScore()).isEqualTo(9);
    }

    @Test
    void un_token_inventato_e_un_404() throws Exception {
        mvc.perform(get("/api/public/nps/inventato").with(from("198.51.100.11"))).andExpect(status().isNotFound());
    }
}
