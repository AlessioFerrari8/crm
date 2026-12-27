package it.northleap.backend.config;

import it.northleap.backend.i18n.Messages;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupGateTest {

    private StartupGate gate;

    private MockHttpServletResponse get(String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.addHeader("Accept-Language", "en-US,it;q=0.5");
        MockHttpServletResponse response = new MockHttpServletResponse();
        gate.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void theApiWaitsForTheStartupWorkToFinish() throws Exception {
        gate = new StartupGate(new Messages(), JsonMapper.builder().build());

        MockHttpServletResponse early = get("/api/records/contact/query");
        assertEquals(503, early.getStatus());
        assertEquals("5", early.getHeader("Retry-After"));
        assertTrue(early.getContentAsString().contains("Update in progress"), early.getContentAsString());
        assertEquals(200, get("/index.html").getStatus());

        gate.open();
        assertEquals(200, get("/api/records/contact/query").getStatus());
    }
}
