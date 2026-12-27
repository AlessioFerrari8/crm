package it.northleap.backend.authz;

import com.jayway.jsonpath.JsonPath;
import it.northleap.backend.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Valori troppo lunghi sulle rotte di accesso e utenti: si rifiutano prima di arrivare a bcrypt o al database. */
class InputLimitsTest extends AbstractAuthzTest {

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, RequestPostProcessor who, String json) throws Exception {
        return mvc.perform(request.with(who).contentType(MediaType.APPLICATION_JSON).content(json)).andReturn().getResponse();
    }

    @Test
    void oversizedCredentialsAreRefused() throws Exception {
        String huge = "a".repeat(5000);
        assertEquals(400, send(post("/api/auth/login"), anonymous(), "{\"email\":\"a@test.com\",\"password\":\"%s\"}".formatted(huge)).getStatus());
        assertEquals(400, send(post("/api/portal/auth/login"), anonymous(), "{\"email\":\"a@test.com\",\"password\":\"%s\"}".formatted(huge)).getStatus());
        assertEquals(400, send(post("/api/auth/mfa/verify"), anonymous(), "{\"mfaToken\":\"%s\",\"code\":\"123456\"}".formatted(huge)).getStatus());
        assertEquals(400, send(post("/api/users/accept-invite"), anonymous(),
                "{\"token\":\"%s\",\"name\":\"Ada\",\"password\":\"Nuova123!\"}".formatted(huge)).getStatus());
    }

    // bcrypt si ferma a 72 byte e l'encoder lancia un'eccezione: chi sceglieva una frase lunga riceveva "Errore interno"
    @Test
    void aPasswordLongerThanBcryptReadsIsExplained() throws Exception {
        User owner = user(systemRole("owner"));
        User target = user(systemRole("viewer"));
        for (String password : new String[]{"Aa1!" + "x".repeat(70), "Aa1!" + "è".repeat(35)}) {
            MockHttpServletResponse reset = send(patch("/api/users/{id}/password", target.getId()), as(owner), "{\"password\":\"%s\"}".formatted(password));
            assertEquals(400, reset.getStatus());
            assertEquals("Password troppo lunga: al massimo 72 caratteri, meno se contiene accenti o emoji",
                    JsonPath.read(reset.getContentAsString(java.nio.charset.StandardCharsets.UTF_8), "$.message"));
        }
        assertEquals(204, send(patch("/api/users/{id}/password", target.getId()), as(owner), "{\"password\":\"%s\"}".formatted("Aa1!" + "x".repeat(68))).getStatus());
    }

    @Test
    void oversizedNamesAreRefused() throws Exception {
        User owner = user(systemRole("owner"));
        String huge = "n".repeat(300);
        assertEquals(400, send(patch("/api/users/{id}", owner.getId()), as(owner), "{\"name\":\"%s\"}".formatted(huge)).getStatus());
        assertEquals(400, send(post("/api/roles"), as(owner), "{\"key\":\"r%s\",\"label\":\"%s\"}".formatted(System.nanoTime(), huge)).getStatus());
        assertEquals(400, send(post("/api/api-keys"), as(owner), "{\"name\":\"%s\",\"roleKey\":\"viewer\"}".formatted(huge)).getStatus());
        assertEquals(400, send(post("/api/users/invite"), as(owner),
                "{\"email\":\"%s@test.com\",\"roleKey\":\"%s\"}".formatted(UUID.randomUUID(), huge)).getStatus());
    }
}
