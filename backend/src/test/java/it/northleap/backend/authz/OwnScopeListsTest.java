package it.northleap.backend.authz;

import it.northleap.backend.entities.Campaign;
import it.northleap.backend.entities.CampaignRecipient;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import it.northleap.backend.repositories.CampaignRecipientRepository;
import it.northleap.backend.repositories.CampaignRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Duplicati e destinatari delle campagne partono dai record: con scope OWN mostrano solo i propri. */
class OwnScopeListsTest extends AbstractAuthzTest {

    @Autowired private CampaignRepository campaigns;
    @Autowired private CampaignRecipientRepository recipients;

    @Test
    void duplicatesOfOthersStayHidden() throws Exception {
        String name = "Dup" + UUID.randomUUID();
        User me = user(role(rw("product", PermScope.OWN)));
        User other = user();
        record("product", other, "name", name + " A");
        record("product", other, "name", name + " B");
        record("product", me, "name", name + " C");

        mvc.perform(get("/api/records/duplicates/product").with(as(me))).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/records/duplicates/product").with(withKey(apiKey(role(rw("product", PermScope.OWN))))))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));

        record("product", me, "name", name + " D");
        mvc.perform(get("/api/records/duplicates/product").with(as(me))).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void recipientsAreOnlyTheReadableOnes() throws Exception {
        User me = user(role(ro("campaign", PermScope.ALL), ro("contact", PermScope.OWN)));
        Campaign campaign = new Campaign();
        campaign.setName("Prova");
        campaign.setSubject("Prova");
        campaign.setBodyHtml("<p>x</p>");
        campaign.setBodyText("x");
        campaign.setTrackingSecret("segreto");
        campaign = campaigns.save(campaign);
        String mine = to(campaign, record("contact", me, "firstName", "Mio", "type", "private"));
        String theirs = to(campaign, record("contact", user(), "firstName", "Altrui", "type", "private"));

        String url = "/api/campaigns/" + campaign.getId() + "/recipients";
        mvc.perform(get(url).with(as(me))).andExpect(status().isOk()).andExpect(jsonPath("$[*].email", contains(mine)));
        mvc.perform(get(url + "?status=PENDING").with(as(me))).andExpect(jsonPath("$[*].email", contains(mine)));
        mvc.perform(get(url + "?status=SENT").with(as(me))).andExpect(jsonPath("$", hasSize(0)));

        User all = user(role(ro("campaign", PermScope.ALL), ro("contact", PermScope.ALL)));
        mvc.perform(get(url).with(as(all))).andExpect(jsonPath("$[*].email", containsInAnyOrder(mine, theirs)));
        User none = user(role(ro("campaign", PermScope.ALL)));
        mvc.perform(get(url).with(as(none))).andExpect(status().isForbidden());
    }

    private String to(Campaign campaign, Record contact) {
        CampaignRecipient r = new CampaignRecipient();
        r.setCampaign(campaign);
        r.setRecordId(contact.getId());
        r.setEmail(UUID.randomUUID() + "@cliente.com");
        r.setToken(UUID.randomUUID().toString());
        return recipients.save(r).getEmail();
    }
}
