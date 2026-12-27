package it.northleap.backend.customers;

import it.northleap.backend.authz.AbstractAuthzTest;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerListTest extends AbstractAuthzTest {

    // ogni test cerca il proprio segno: il database è condiviso con gli altri
    private final String tag = "k" + UUID.randomUUID().toString().substring(0, 8);

    private User reader(PermScope companies, PermScope contacts) {
        return user(role(ro("company", companies), ro("contact", contacts)));
    }

    private ResultActions find(User user, String... extra) throws Exception {
        var request = get("/api/customers").param("q", tag);
        for (int i = 0; i < extra.length; i += 2) {
            request.param(extra[i], extra[i + 1]);
        }
        return mvc.perform(request.with(as(user)));
    }

    private Record company(User owner, String name) {
        return record("company", owner, "name", name + " " + tag, "city", "Trento", "vat", "01234567890");
    }

    private Record person(User owner, String name, Object... more) {
        Record r = record("contact", owner, more);
        r.setTitle(name + " " + tag);
        return records.save(r);
    }

    @Test
    void unionIsOrderedByTitleAndSkipsPeopleOfAFirmAndDeleted() throws Exception {
        User me = reader(PermScope.ALL, PermScope.ALL);
        Record firm = company(me, "beta");
        person(me, "Alfa", "mobile", "333 1234567");
        person(me, "Gamma", "company", firm.getId().toString());
        Record gone = company(me, "delta");
        gone.setDeleted(true);
        records.save(gone);
        person(me, "Epsilon", "company", gone.getId().toString());

        find(me).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].title").value("Alfa " + tag))
                .andExpect(jsonPath("$.items[0].objectKey").value("contact"))
                .andExpect(jsonPath("$.items[0].phone").value("333 1234567"))
                .andExpect(jsonPath("$.items[1].title").value("beta " + tag))
                .andExpect(jsonPath("$.items[1].city").value("Trento"))
                .andExpect(jsonPath("$.items[1].vat").value("01234567890"))
                .andExpect(jsonPath("$.items[2].title").value("Epsilon " + tag))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
        find(me, "kind", "company").andExpect(jsonPath("$.total").value(1));
        find(me, "kind", "private").andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void pagesNeverRepeatEvenWithEqualTitles() throws Exception {
        User me = reader(PermScope.ALL, PermScope.ALL);
        company(me, "Stesso");
        person(me, "Stesso");
        company(me, "Stesso");
        company(me, "Zeta");
        java.util.List<String> seen = new java.util.ArrayList<>();
        String cursor = "";
        do {
            String body = find(me, "limit", "1", "cursor", cursor).andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(4)).andReturn().getResponse().getContentAsString();
            seen.add(com.jayway.jsonpath.JsonPath.read(body, "$.items[0].id"));
            cursor = com.jayway.jsonpath.JsonPath.read(body, "$.nextCursor");
        } while (cursor != null && seen.size() < 10);
        org.assertj.core.api.Assertions.assertThat(seen).hasSize(4).doesNotHaveDuplicates();
    }

    @Test
    void eachHalfAppliesItsOwnScope() throws Exception {
        User other = user();
        User me = reader(PermScope.OWN, PermScope.ALL);
        company(me, "mia");
        company(other, "altrui");
        person(other, "privato");

        find(me).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].title").value("mia " + tag))
                .andExpect(jsonPath("$.items[1].title").value("privato " + tag));
    }

    @Test
    void withoutContactPermissionOnlyCompaniesAndWithNoneNothing() throws Exception {
        User me = user(role(ro("company", PermScope.ALL)));
        company(me, "sola");
        person(me, "privato");

        find(me).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].objectKey").value("company"));
        find(user(role())).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void invalidParametersAreABadRequest() throws Exception {
        User me = reader(PermScope.ALL, PermScope.ALL);
        for (String cursor : new String[]{"%%%", "abc", "bm90LWEtdXVpZC1ub3QtYS11dWlkLW5vdC1hLXV1aWQtbm90"}) {
            find(me, "cursor", cursor).andExpect(status().isBadRequest());
        }
        find(me, "kind", "boh").andExpect(status().isBadRequest());
        find(me, "limit", "tanti").andExpect(status().isBadRequest());
    }
}
