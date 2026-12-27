package it.northleap.backend.calendar;

import it.northleap.backend.AbstractWebTest;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.endsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// le due rotte avevano un refuso ("(google/callback" e "/accoumts/{id}"): il collegamento non finiva mai
class CalendarControllerTest extends AbstractWebTest {

    private final Actor actor = new Actor(UUID.randomUUID(), ActorType.USER, "u@example.test", List.of());

    @Test
    void il_ritorno_da_google_arriva_al_controller() throws Exception {
        mvc.perform(get("/api/calendar/google/callback").param("error", "access_denied").with(as(actor)))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", endsWith("/preferences?calendar=denied")));
    }

    @Test
    void scollegare_un_calendario_arriva_al_service() throws Exception {
        mvc.perform(delete("/api/calendar/accounts/{id}", UUID.randomUUID()).with(as(actor)).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Calendario non trovato"));
    }
}
