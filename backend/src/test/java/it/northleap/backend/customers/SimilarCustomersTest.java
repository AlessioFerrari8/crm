package it.northleap.backend.customers;

import it.northleap.backend.authz.AbstractAuthzTest;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SimilarCustomersTest extends AbstractAuthzTest {

    // valori diversi a ogni test: il database è condiviso con gli altri
    private final String mail = "m" + UUID.randomUUID() + "@ditta.it";
    private final String number = "3" + ThreadLocalRandom.current().nextInt(100_000_000, 999_999_999);
    private final String vat = String.valueOf(ThreadLocalRandom.current().nextLong(10_000_000_000L, 99_999_999_999L));

    private User reader(PermScope scope) {
        return user(role(ro("company", scope), ro("contact", scope), ro("lead", scope)));
    }

    private ResultActions similar(User user, String... params) throws Exception {
        var request = get("/api/customers/similar");
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request.with(as(user)));
    }

    @Test
    void phoneComparesTheLastNineDigits() throws Exception {
        User me = reader(PermScope.ALL);
        record("contact", me, "firstName", "Ugo", "city", "Rovereto",
                "mobile", number.substring(0, 3) + "/" + number.substring(3, 6) + "." + number.substring(6));

        similar(me, "phone", "+39 " + number.substring(0, 3) + " " + number.substring(3))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].objectKey").value("contact"))
                .andExpect(jsonPath("$[0].city").value("Rovereto"))
                .andExpect(jsonPath("$[0].reason").value("phone"));
        similar(me, "phone", number.substring(4)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void strongestFirstAtMostThreeWithoutTheExcludedAndTheDeleted() throws Exception {
        User me = reader(PermScope.ALL);
        String name = "Idraulica " + UUID.randomUUID().toString().substring(0, 8);
        record("company", me, "name", name);
        record("company", me, "name", "Altra", "vat", "IT" + vat);
        record("lead", me, "name", "Contatto web", "phone", number);
        Record byMail = record("contact", me, "firstName", "Ada", "email", mail.toUpperCase(), "phone", number);
        Record gone = record("company", me, "name", "Chiusa", "email", mail);
        gone.setDeleted(true);
        records.save(gone);
        String[] all = {"email", mail, "phone", number, "vat", "IT " + vat, "name", name};

        similar(me, all).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].reason").value("email"))
                .andExpect(jsonPath("$[1].reason").value("phone"))
                .andExpect(jsonPath("$[2].reason").value("vat"));
        similar(me, "email", mail, "name", name, "excludeId", byMail.getId().toString())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reason").value("name"));
        similar(me, "name", name.substring(0, 2)).andExpect(jsonPath("$.length()").value(0));
        similar(me).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        similar(me, "excludeId", "boh").andExpect(status().isBadRequest());
    }

    @Test
    void nothingOutsideTheScopeOrThePermissionIsMentioned() throws Exception {
        User other = user();
        record("company", other, "name", "Altrui", "email", mail);
        record("lead", other, "name", "Lead altrui", "email", mail);

        similar(reader(PermScope.OWN), "email", mail).andExpect(jsonPath("$.length()").value(0));
        similar(user(role(ro("lead", PermScope.ALL))), "email", mail)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].objectKey").value("lead"));
        similar(user(role()), "email", mail).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void sixtyCallsAMinutePerUser() throws Exception {
        User me = reader(PermScope.ALL);
        for (int i = 0; i < 60; i++) {
            similar(me).andExpect(status().isOk());
        }
        similar(me).andExpect(status().isTooManyRequests());
        similar(reader(PermScope.ALL)).andExpect(status().isOk());
    }
}
