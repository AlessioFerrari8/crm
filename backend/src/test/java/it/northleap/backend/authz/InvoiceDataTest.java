package it.northleap.backend.authz;

import com.jayway.jsonpath.JsonPath;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Gli importi di preventivi, fatture e articoli che esistono già non cambiano da soli. */
class InvoiceDataTest extends AbstractAuthzTest {

    private User owner;

    @BeforeEach
    void owner() {
        owner = user(systemRole("owner"));
    }

    private String send(MockHttpServletRequestBuilder request, String json) throws Exception {
        return mvc.perform(request.with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private Record created(String type, String data) throws Exception {
        String body = send(post("/api/records/{key}", type), "{\"data\":" + data + "}");
        return records.findById(UUID.fromString(JsonPath.read(body, "$.id"))).orElseThrow();
    }

    private static String text(Record r, String key) {
        return String.valueOf(r.getData().get(key));
    }

    @Test
    void anImportedDocumentKeepsItsTotals() throws Exception {
        Record invoice = created("invoice", "{\"subtotal\":\"100,00\",\"vatTotal\":\"22,00\",\"total\":\"122,00\"}");
        assertThat(text(invoice, "total")).isEqualTo("122.0");
        assertThat(text(invoice, "amount")).isEqualTo("122.0");
        assertThat(text(invoice, "vatTotal")).isEqualTo("22.0");
        assertThat(text(created("quote", "{\"total\":122}"), "total")).isEqualTo("122.0");

        // dopo la nascita il totale torna di sola lettura
        send(patch("/api/records/invoice/{id}", invoice.getId()), "{\"data\":{\"total\":1}}");
        assertThat(text(reload(invoice), "total")).isEqualTo("122.0");
    }

    @Test
    void anInvoiceWrittenWithTheOldAmountHasATotal() throws Exception {
        assertThat(text(created("invoice", "{\"amount\":5000}"), "total")).isEqualTo("5000.0");
    }

    @Test
    void aNoteDoesNotTurnAnOldInvoiceIntoADraft() throws Exception {
        Record one = record("invoice", owner, "number", "V-" + UUID.randomUUID(), "total", 100);
        send(patch("/api/records/invoice/{id}", one.getId()), "{\"data\":{\"notes\":\"pagata a mano\"}}");
        assertThat(reload(one).getStatus()).isNull();

        send(post("/api/records/invoice/bulk"), "{\"action\":\"UPDATE\",\"ids\":[\"%s\"],\"set\":{\"notes\":\"x\"}}".formatted(one.getId()));
        assertThat(reload(one).getStatus()).isNull();
        assertThat(reload(one).getData()).doesNotContainKey("status");
    }

    @Test
    void aSmallPriceSurvivesAnUnrelatedEdit() throws Exception {
        Record screw = record("product", owner, "name", "Vite", "price", 0.0125);
        send(patch("/api/records/product/{id}", screw.getId()), "{\"data\":{\"name\":\"Vite zincata\"}}");
        assertThat(text(reload(screw), "price")).isEqualTo("0.0125");
    }
}
