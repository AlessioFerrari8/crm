package app.crm.controllers;

import app.crm.authz.AbstractAuthzTest;
import app.crm.entities.ObjectType;
import app.crm.entities.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// un tipo numerato apposta, con i formati delle fatture: gli altri test creano fatture vere
class NumberingTest extends AbstractAuthzTest {

    private static final int YEAR = LocalDate.now().getYear();

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;

    private User admin;
    private String type;

    @BeforeEach
    void aNumberedType() throws Exception {
        admin = user(systemRole("admin"));
        type = "bill_" + UUID.randomUUID().toString().substring(0, 8);
        mvc.perform(post("/api/objects").with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("key", type, "label", "Ricevuta", "pluralLabel", "Ricevute",
                        "fields", List.of(Map.of("key", "number", "label", "Numero", "type", "TEXT"))))))
                .andExpect(status().isOk());
        ObjectType numbered = objectTypes.findByKey(type).orElseThrow();
        numbered.setNumberingField("number");
        numbered.setNumberingPrefix("FT");
        numbered.setNumberingUseYear(true);
        numbered.setNumberingPadding(4);
        objectTypes.save(numbered);
    }

    @AfterEach
    void removeTheType() {
        jdbc.update("UPDATE object_type SET numbering_field = NULL, is_enabled = false WHERE key = ?", type);
    }

    private ResultActions startFrom(User who, long next) throws Exception {
        return mvc.perform(put("/api/numbering/" + type).with(as(who)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"next\":" + next + "}"));
    }

    private String create() throws Exception {
        String body = mvc.perform(post("/api/records/" + type).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"data\":{}}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("data").get("number").asString();
    }

    private static String number(int year, int n) {
        return "FT%d-%04d".formatted(year, n);
    }

    @Test
    void afterFortyOneComesFortyTwoAndNeverTwice() throws Exception {
        startFrom(admin, 42).andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(YEAR))
                .andExpect(jsonPath("$.lastUsed").value(nullValue()))
                .andExpect(jsonPath("$.example").value(number(YEAR, 42)));
        assertEquals(number(YEAR, 42), create());

        startFrom(admin, 42).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NUMBERING_USED"))
                .andExpect(jsonPath("$.params.document").value(number(YEAR, 42)));
        startFrom(admin, 41).andExpect(status().isConflict());
        assertEquals(number(YEAR, 43), create());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE resource = 'numbering' "
                + "AND resource_id = ?", Integer.class, type));
    }

    @Test
    void aWrongStartCanBeCorrectedUntilItIsUsed() throws Exception {
        startFrom(admin, 420).andExpect(status().isOk());
        startFrom(admin, 42).andExpect(status().isOk());
        assertEquals(number(YEAR, 42), create());
        startFrom(admin, 420).andExpect(status().isOk());
        startFrom(admin, 43).andExpect(status().isOk()).andExpect(jsonPath("$.lastUsed").value(42));
        assertEquals(number(YEAR, 43), create());
    }

    @Test
    void aNumberWrittenByHandCountsEvenInTheTrash() throws Exception {
        record(type, admin, "number", number(YEAR, 77));
        jdbc.update("UPDATE record SET is_deleted = true WHERE data ->> 'number' = ?", number(YEAR, 77));
        record(type, admin, "number", "FT" + YEAR + "-bis");
        startFrom(admin, 77).andExpect(status().isConflict());
        startFrom(admin, 78).andExpect(status().isOk());
    }

    @Test
    void aNumberWrittenByHandAheadIsSkippedWhenItsTurnComes() throws Exception {
        record(type, admin, "number", number(YEAR, 1));
        record(type, admin, "number", number(YEAR, 3));
        record(type, admin, "number", number(YEAR, 4));
        assertEquals(number(YEAR, 2), create());
        mvc.perform(get("/api/numbering").with(as(admin)))
                .andExpect(jsonPath("$[?(@.type == '" + type + "')].example", contains(number(YEAR, 5))));
        assertEquals(number(YEAR, 5), create());
    }

    @Test
    void theNewYearStartsFromOne() throws Exception {
        jdbc.update("INSERT INTO document_sequence (id, object_key, year, counter) VALUES (?, ?, ?, 90)",
                UUID.randomUUID(), type, YEAR - 1);
        record(type, admin, "number", number(YEAR - 1, 90));
        mvc.perform(get("/api/numbering").with(as(admin))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].type", hasItem("invoice")))
                .andExpect(jsonPath("$[?(@.type == '" + type + "')].example", contains(number(YEAR, 1))));
        startFrom(admin, 5).andExpect(status().isOk());
        assertEquals(90, jdbc.queryForObject("SELECT counter FROM document_sequence WHERE object_key = ? AND year = ?",
                Integer.class, type, YEAR - 1));
    }

    @Test
    void twoChangesAndADocumentAtTheSameTimeStayInLine() throws Exception {
        CyclicBarrier start = new CyclicBarrier(3);
        Callable<Integer> change = () -> {
            start.await();
            return startFrom(admin, 42).andReturn().getResponse().getStatus();
        };
        Callable<Integer> document = () -> {
            start.await();
            create();
            return 200;
        };
        List<Integer> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(3)) {
            for (Future<Integer> done : pool.invokeAll(List.of(change, change, document))) answers.add(done.get());
        }
        // la seconda modifica può arrivare quando il 42 è già di un documento: rifiutata, mai un doppione
        assertEquals(List.of(), answers.stream().filter(s -> s != 200 && s != 409).toList());
        create();
        create();
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM (SELECT 1 FROM record r JOIN object_type t "
                + "ON t.id = r.object_type_id WHERE t.key = ? GROUP BY r.data ->> 'number' HAVING count(*) > 1) d",
                Integer.class, type));
    }

    @Test
    void outOfRangeUnknownOrNotAllowed() throws Exception {
        startFrom(admin, 0).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NUMBERING_RANGE"));
        startFrom(admin, 1_000_000).andExpect(status().isBadRequest());
        mvc.perform(put("/api/numbering/contact").with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"next\":5}")).andExpect(status().isNotFound());
        startFrom(user(systemRole("member")), 5).andExpect(status().isForbidden());
        mvc.perform(get("/api/numbering").with(as(user(systemRole("manager"))))).andExpect(status().isForbidden());
    }
}
