package it.northleap.backend.authz;

import it.northleap.backend.entities.FieldDef;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.User;
import it.northleap.backend.repositories.FieldDefRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// i tipi creati e cambiati a programma acceso: permessi, regole e nomi nelle due lingue
@Transactional
class ObjectTypesTest extends AbstractAuthzTest {

    @Autowired private FieldDefRepository fields;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private User admin;
    private String key;

    @BeforeEach
    void aNewType() throws Exception {
        admin = user(systemRole("admin"));
        key = "boat_" + UUID.randomUUID().toString().substring(0, 8);
        create(key).andExpect(status().isOk());
    }

    private ResultActions create(String typeKey) throws Exception {
        return send(post("/api/objects"), admin, Map.of("key", typeKey, "label", "Barca", "pluralLabel", "Barche",
                "fields", List.of(Map.of("key", "name", "label", "Nome", "type", "TEXT", "required", true),
                        Map.of("key", "length", "label", "Lunghezza", "type", "TEXT"))));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, User who, Object body) throws Exception {
        return mvc.perform(request.with(as(who)).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private FieldDef field(String type, String fieldKey) {
        return fields.findByObjectType_IdAndKey(objectTypes.findByKey(type).orElseThrow().getId(), fieldKey).orElseThrow();
    }

    @Test
    void aMemberUsesANewTypeAtOnceButOnlyOnTheirOwnRecords() throws Exception {
        User member = user(systemRole("member"));
        send(post("/api/records/" + key), member, Map.of("data", Map.of("name", "Vela"))).andExpect(status().is2xxSuccessful());

        mvc.perform(get("/api/auth/me").with(as(member)))
                .andExpect(jsonPath("$.permissions." + key + ".write").value(true))
                .andExpect(jsonPath("$.permissions." + key + ".scope").value("OWN"))
                .andExpect(jsonPath("$.permissions.apikey").doesNotExist())
                .andExpect(jsonPath("$.disabledModules").isArray());
    }

    @Test
    void theAgentReadsPagesButDoesNotChangeThem() throws Exception {
        User agent = user(systemRole("agent"));
        mvc.perform(get("/api/objects/" + key).with(as(agent))).andExpect(status().isOk());
        send(patch("/api/objects/" + key), agent, Map.of("label", "Nave")).andExpect(status().isForbidden());
    }

    @Test
    void reservedAndTakenKeysAreRefusedInTheLanguageOfTheRequest() throws Exception {
        create("inbox").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OBJECT_KEY_RESERVED"))
                .andExpect(jsonPath("$.params.key").value("inbox"))
                .andExpect(jsonPath("$.message").value(containsString("usata dal programma")));
        send(post("/api/objects").header("Accept-Language", "en"), admin,
                Map.of("key", key, "label", "x", "pluralLabel", "x"))
                .andExpect(jsonPath("$.code").value("OBJECT_KEY_TAKEN"))
                .andExpect(jsonPath("$.message").value(containsString("already a type")));
    }

    @Test
    void theUsersOwnLanguageCountsWhenTheRequestAsksForNone() throws Exception {
        Map<String, Object> preferences = new java.util.HashMap<>(Map.of("currency", "EUR", "groupSeparator", ".",
                "decimalSeparator", ",", "symbolPlacement", "AFTER", "currencyDecimals", 2,
                "truncateTrailingZeros", false, "dateFormat", "dd/MM/yyyy"));
        preferences.putAll(Map.of("locale", "en", "theme", "dark"));
        send(put("/api/me/preferences"), admin, preferences).andExpect(status().isOk());
        // un client che non li conosce non li cancella
        preferences.keySet().removeAll(List.of("locale", "theme"));
        send(put("/api/me/preferences"), admin, preferences)
                .andExpect(jsonPath("$.locale").value("en")).andExpect(jsonPath("$.theme").value("dark"));

        mvc.perform(get("/api/auth/me").with(as(admin))).andExpect(jsonPath("$.locale").value("en"));
        create("inbox").andExpect(jsonPath("$.message").value(containsString("used by the program")));
        preferences.put("locale", "xx");
        send(put("/api/me/preferences"), admin, preferences).andExpect(status().isBadRequest());
    }

    @Test
    void aTypeWithRecordsStaysAndAnEmptyOneLeavesNothing() throws Exception {
        var record = record(key, admin, "name", "Vela");
        flush();
        mvc.perform(delete("/api/objects/" + key).with(as(admin))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.count").value(1));

        records.deleteById(record.getId());
        flush();
        mvc.perform(delete("/api/objects/" + key).with(as(admin))).andExpect(status().isNoContent());
        flush();
        assertEquals(0, jdbc.queryForObject("SELECT (SELECT count(*) FROM object_type WHERE key = ?) "
                + "+ (SELECT count(*) FROM permission WHERE resource = ?) + (SELECT count(*) FROM page WHERE key LIKE ?)",
                Integer.class, key, key, key + ":%"));
    }

    @Test
    void aRequiredFieldChangesNameButNotRules() throws Exception {
        String name = "/api/objects/contact/fields/firstName";
        send(patch(name), admin, Map.of("label", "Nome di battesimo", "type", "TEXT", "required", true, "sortOrder", 3))
                .andExpect(status().isOk());
        assertEquals("Nome di battesimo", field("contact", "firstName").getLabel());

        send(patch(name), admin, Map.of("required", false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FIELD_REQUIRED_LOCKED"));
        // l'ha messo l'utente: può ripensarci
        send(patch("/api/objects/" + key + "/fields/name"), admin, Map.of("required", false)).andExpect(status().isOk());
    }

    @Test
    void aFieldWithValuesKeepsItsType() throws Exception {
        String length = "/api/objects/" + key + "/fields/length";
        send(patch(length), admin, Map.of("type", "LONGTEXT")).andExpect(status().isOk());
        record(key, admin, "name", "Vela", "length", "12 m");
        flush();
        send(patch(length), admin, Map.of("type", "INTEGER")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FIELD_TYPE_IN_USE"));
    }

    @Test
    void namesFollowTheLanguageAndTheEntityStaysItalian() throws Exception {
        ObjectType type = objectTypes.findByKey(key).orElseThrow();
        type.setLabels(Map.of("it", Map.of("one", "Barca", "many", "Barche"), "en", Map.of("one", "Boat", "many", "Boats")));
        field(key, "name").setLabels(Map.of("it", "Nome", "en", "Name"));
        FieldDef length = field(key, "length");
        length.setSection("Dati principali");
        length.setOptions(List.of(Map.of("value", "s", "label", "Corta", "labels", Map.of("it", "Corta", "en", "Short"))));
        flush();

        String url = "/api/objects/" + key;
        mvc.perform(get(url).with(as(admin)).header("Accept-Language", "en"))
                .andExpect(jsonPath("$.label").value("Boat")).andExpect(jsonPath("$.pluralLabel").value("Boats"))
                .andExpect(jsonPath("$.fields[0].label").value("Name"))
                .andExpect(jsonPath("$.fields[1].options[0].label").value("Short"))
                .andExpect(jsonPath("$.fields[1].section").value("Dati principali"))
                .andExpect(jsonPath("$.fields[1].sectionLabel").value("Main details"));
        mvc.perform(get(url).with(as(admin)).header("Accept-Language", "it"))
                .andExpect(jsonPath("$.label").value("Barca")).andExpect(jsonPath("$.fields[0].label").value("Nome"));
        flush();
        assertEquals("Barca", objectTypes.findByKey(key).orElseThrow().getLabel());

        // chi lavora in inglese cambia il nome inglese
        send(patch(url).header("Accept-Language", "en"), admin, Map.of("label", "Ship"))
                .andExpect(jsonPath("$.label").value("Ship")).andExpect(jsonPath("$.labels.it.one").value("Barca"));
        send(patch(url + "/fields/length").header("Accept-Language", "en"), admin,
                Map.of("options", List.of(Map.of("value", "s", "label", "Tiny"))))
                .andExpect(jsonPath("$.fields[1].options[0].label").value("Tiny"));
        flush();
        assertEquals("Barca", objectTypes.findByKey(key).orElseThrow().getLabel());
        assertEquals("Corta", field(key, "length").getOptions().get(0).get("label"));
    }

    // il frontend legge le proprietà dell'entità: la vista ne aggiunge, non ne toglie e non ne cambia
    @Test
    void theViewKeepsEveryPropertyTheEntityHad() throws Exception {
        MvcResult result = mvc.perform(get("/api/objects/contact").with(as(admin))).andExpect(status().isOk()).andReturn();
        JsonNode view = json.readTree(result.getResponse().getContentAsString());
        JsonNode entity = json.readTree(json.writeValueAsString(objectTypes.findByKey("contact").orElseThrow()));

        entity.propertyStream().filter(p -> !p.getKey().equals("fields"))
                .forEach(p -> assertEquals(p.getValue(), view.get(p.getKey()), p.getKey()));
        for (int i = 0; i < entity.get("fields").size(); i++) {
            JsonNode now = view.get("fields").get(i);
            entity.get("fields").get(i).propertyStream()
                    .forEach(p -> assertEquals(p.getValue(), now.get(p.getKey()), p.getKey()));
        }
    }

    @Test
    void aContactNeedsOnlyAFirstNameAndKeepsItsNote() throws Exception {
        send(post("/api/records/contact"), admin, Map.of("data", Map.of("firstName", "Marta", "notes", "richiamare")))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.data.type").value("private")).andExpect(jsonPath("$.data.notes").value("richiamare"));
    }

    @Test
    void aDetailCarriesItsType() throws Exception {
        var record = record(key, admin, "name", "Vela");
        flush();
        mvc.perform(get("/api/records/" + key + "/" + record.getId()).with(as(admin)))
                .andExpect(jsonPath("$.object.key").value(key)).andExpect(jsonPath("$.object.hasRecords").value(true));
    }

    @Test
    void peopleWhoLeftAreListedOnlyOnRequest() throws Exception {
        User gone = user(systemRole("viewer"));
        gone.setActive(false);
        users.saveAndFlush(gone);
        User viewer = user(role(ro("contact", PermScope.OWN)));
        String id = gone.getId().toString();
        mvc.perform(get("/api/users/options").with(as(viewer))).andExpect(jsonPath("$[*].id", not(hasItem(id))));
        mvc.perform(get("/api/users/options?includeInactive=true").with(as(viewer)))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].active", contains(false)));
    }
}
