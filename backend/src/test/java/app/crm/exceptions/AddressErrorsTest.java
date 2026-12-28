package app.crm.exceptions;

import app.crm.authz.AbstractAuthzTest;
import app.crm.entities.User;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AddressErrorsTest extends AbstractAuthzTest {

    @Test
    void anAddressWithAnInvalidIdIsNotFound() throws Exception {
        User owner = user(systemRole("owner"));

        mvc.perform(get("/api/records/quote/pdf").with(as(owner)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ADDRESS_NOT_FOUND"));
    }

    @Test
    void aQueryParameterOfTheWrongTypeIsABadRequest() throws Exception {
        User owner = user(systemRole("owner"));

        mvc.perform(get("/api/records/duplicates/company?threshold=abc").with(as(owner))
                        .header("Accept-Language", "en"))
                .andExpect(status().isBadRequest());
    }
}
