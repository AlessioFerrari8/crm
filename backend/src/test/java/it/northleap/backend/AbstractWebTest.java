package it.northleap.backend;

import it.northleap.backend.security.Actor;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

// Richieste HTTP contro la catena di sicurezza vera. Niente @AutoConfigureMockMvc: cambierebbe la chiave di cache del
// contesto, e un secondo contesto con ddl-auto=create rifarebbe lo schema sotto i piedi al primo
public abstract class AbstractWebTest extends AbstractIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    protected MockMvc mvc;

    @BeforeEach
    void setUpMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    // l'Actor è l'attributo che JwtAuthenticationFilter metterebbe sulla richiesta
    protected static RequestPostProcessor as(Actor actor) {
        return request -> {
            request.setAttribute(Actor.REQUEST_ATTRIBUTE, actor);
            return user(String.valueOf(actor.id())).postProcessRequest(request);
        };
    }

    // il RateLimiter è uno solo per tutto il contesto: ogni test usa un IP suo
    protected static RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
