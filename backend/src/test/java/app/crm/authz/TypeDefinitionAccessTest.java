package app.crm.authz;

import app.crm.entities.PermScope;
import app.crm.entities.User;
import app.crm.portal.PortalTokenService;
import app.crm.portal.PortalUser;
import app.crm.portal.PortalUserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Base64;
import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Chi lavora su un tipo ne legge la definizione anche senza il permesso "page". Degli altri tipi non sa niente
class TypeDefinitionAccessTest extends AbstractAuthzTest {

    private static final String LIST = "/api/objects";

    @Autowired private PortalUserRepository portalUsers;
    @Autowired private PortalTokenService portalTokens;

    @Test
    void aHandMadeRoleReadsOnlyTheTypesItWorksOn() throws Exception {
        User technician = user(role(rw("company", PermScope.ALL), ro("product", PermScope.ALL), rw("task", PermScope.OWN)));

        mvc.perform(get(LIST).with(as(technician))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].key", containsInAnyOrder("company", "product", "task")));
        mvc.perform(get(LIST + "/task").with(as(technician))).andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.length()").isNotEmpty());
        // come un tipo che non esiste
        for (String key : new String[]{"invoice", "never_made"}) {
            mvc.perform(get(LIST + "/" + key).with(as(technician))).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("OBJECT_NOT_FOUND")).andExpect(jsonPath("$.fields").doesNotExist());
        }
    }

    @Test
    void everythingElseIsAsClosedAsBefore() throws Exception {
        User technician = user(role(rw("company", PermScope.ALL)));
        mvc.perform(get(LIST + "?all=true").with(as(technician))).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").with(as(technician))).andExpect(status().isForbidden());
        mvc.perform(patch(LIST + "/company").with(as(technician)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"label\":\"X\"}")).andExpect(status().isForbidden());
        // una riga di permesso senza niente di acceso non è un permesso
        User nobody = user(role(new Perm("company", false, false, false, PermScope.ALL)));
        mvc.perform(get(LIST).with(as(nobody))).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(LIST + "/company").with(as(nobody))).andExpect(status().isNotFound());
    }

    @Test
    void anApiKeyStillNeedsReadOnPages() throws Exception {
        String records = apiKey(role(rw("company", PermScope.ALL)));
        for (String url : new String[]{LIST, LIST + "/company", LIST + "?all=true"}) {
            mvc.perform(get(url).with(withKey(records))).andExpect(status().isForbidden());
        }
        String pages = apiKey(role(ro("page", PermScope.ALL)));
        mvc.perform(get(LIST).with(withKey(pages))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].key", hasItems("company", "contact")));
    }

    @Test
    void customersAndPublicLinksReadNoDefinition() throws Exception {
        PortalUser customer = new PortalUser();
        customer.setEmail("p" + UUID.randomUUID() + "@test.com");
        customer.setContactRecordId(record("contact", null, "firstName", "Cliente").getId());
        customer = portalUsers.save(customer);
        // il segreto del profilo di test non è base64: per avere una sessione di portale vera se ne mette uno valido
        Object configured = ReflectionTestUtils.getField(portalTokens, "secret");
        ReflectionTestUtils.setField(portalTokens, "secret", Base64.getEncoder().encodeToString(new byte[48]));
        try {
            Cookie session = new Cookie(PortalTokenService.COOKIE, portalTokens.issue(customer));
            mvc.perform(get("/api/portal/me").cookie(session)).andExpect(status().isOk());
            for (String url : new String[]{LIST, LIST + "/contact", "/api/users/options"}) {
                mvc.perform(get(url).cookie(session)).andExpect(status().isUnauthorized());
                mvc.perform(get(url).param("t", "x").param("s", "x").with(anonymous())).andExpect(status().isUnauthorized());
            }
        } finally {
            ReflectionTestUtils.setField(portalTokens, "secret", configured);
        }
    }
}
