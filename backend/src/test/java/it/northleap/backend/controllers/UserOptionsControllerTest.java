package it.northleap.backend.controllers;

import com.jayway.jsonpath.JsonPath;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.User;
import it.northleap.backend.portal.PortalAuthenticationFilter;
import it.northleap.backend.portal.PortalTokenService;
import it.northleap.backend.portal.PortalUser;
import it.northleap.backend.portal.PortalUserRepository;
import it.northleap.backend.today.WebTestBase;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserOptionsControllerTest extends WebTestBase {

    private static final String URL = "/api/users/options";

    @Autowired private PortalUserRepository portalUsers;
    @Autowired private PortalTokenService portalTokens;
    @Autowired private PortalAuthenticationFilter portalFilter;
    @Autowired private WebApplicationContext context;

    @Test
    void everySignedInUserGetsIdAndNameOfActiveUsersOrderedByName() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        User zeta = user("zeta " + tag);
        User alfa = user("Alfa " + tag);
        User gone = user("Beta " + tag);
        gone.setActive(false);
        users.save(gone);
        // nessun permesso, nemmeno un ruolo
        User nobody = user("Gamma " + tag);

        for (User caller : List.of(nobody, user("Viewer " + tag, systemRole("viewer")))) {
            String body = mvc.perform(get(URL).with(as(caller)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            List<Map<String, Object>> all = JsonPath.read(body, "$");
            assertThat(all).allSatisfy(o -> assertThat(o).containsOnlyKeys("id", "name", "active"));
            List<String> mine = all.stream().map(o -> String.valueOf(o.get("name")))
                    .filter(n -> n.endsWith(tag) && !n.startsWith("Viewer")).toList();
            assertThat(mine).containsExactly(alfa.getName(), nobody.getName(), zeta.getName());
            assertThat(body).doesNotContain("@test.com");
        }
    }

    @Test
    void withoutASessionIsUnauthorized() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void aCustomerPortalSessionIsNotEnough() throws Exception {
        PortalUser customer = new PortalUser();
        customer.setEmail("p" + UUID.randomUUID() + "@test.com");
        customer.setContactRecordId(record("contact", null, "firstName", "Cliente").getId());
        customer = portalUsers.save(customer);
        // il filtro del portale sta fuori dalla catena di Spring Security: MockMvc va montato con anche quello
        MockMvc withPortal = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(portalFilter).apply(springSecurity()).build();
        // il segreto del profilo di test non è base64: per avere una sessione di portale vera se ne mette uno valido
        Object configured = ReflectionTestUtils.getField(portalTokens, "secret");
        ReflectionTestUtils.setField(portalTokens, "secret", Base64.getEncoder().encodeToString(new byte[48]));
        try {
            String token = portalTokens.issue(customer);
            withPortal.perform(get("/api/portal/me").cookie(new Cookie(PortalTokenService.COOKIE, token)))
                    .andExpect(status().isOk());

            withPortal.perform(get(URL).cookie(new Cookie(PortalTokenService.COOKIE, token)))
                    .andExpect(status().isUnauthorized());
            withPortal.perform(get(URL).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        } finally {
            ReflectionTestUtils.setField(portalTokens, "secret", configured);
        }
    }

    @Test
    void anApiKeyNeedsReadOnUsers() throws Exception {
        mvc.perform(get(URL).with(withKey(apiKey(null)))).andExpect(status().isForbidden());
        mvc.perform(get(URL).with(withKey(apiKey(role(ro("contact", PermScope.ALL))))))
                .andExpect(status().isForbidden());
        mvc.perform(get(URL).with(withKey(apiKey(role(ro("user", PermScope.ALL))))))
                .andExpect(status().isOk());
    }
}
