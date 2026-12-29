package app.crm.modules;

import app.crm.authz.AbstractAuthzTest;
import app.crm.config.migration.InstallationState;
import app.crm.config.migration.KeepModulesOn;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// spegnere un modulo toglie tutto dalla vista e non cancella niente. Senza transazione: annullare vale a modifica scritta
class ModulesTest extends AbstractAuthzTest {

    @Autowired private ModuleService modules;
    @Autowired private AppModuleRepository rows;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;

    private User admin;

    @BeforeEach
    void anAdministrator() {
        admin = user(systemRole("admin"));
    }

    @AfterEach
    void everythingOnAgain() {
        rows.deleteAll();
        jdbc.update("UPDATE object_type SET is_enabled = true, public_form = false");
        modules.refresh();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, User who, Object body) throws Exception {
        return mvc.perform(request.with(as(who)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions turn(String key, boolean enabled) throws Exception {
        return send(put("/api/modules/" + key), admin, Map.of("enabled", enabled));
    }

    private ResultActions read(String url) throws Exception {
        return mvc.perform(get(url).with(as(admin)));
    }

    @Test
    void whatIsOffAnswers404AndComesBackAsItWas() throws Exception {
        String word = "zq" + UUID.randomUUID().toString().substring(0, 8);
        Record lead = record("lead", admin, "name", word);
        jdbc.update("UPDATE object_type SET public_form = true WHERE key = 'lead'");
        String url = "/api/records/lead/" + lead.getId();
        read(url).andExpect(status().isOk());

        turn("leads", false).andExpect(status().isOk());

        read(url).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MODULE_OFF"))
                .andExpect(jsonPath("$.params.module").value("Richieste e trattative"));
        mvc.perform(get(url).with(as(admin)).header("Accept-Language", "en"))
                .andExpect(jsonPath("$.message", containsString("Enquiries and deals")));
        send(post("/api/records/lead"), admin, Map.of("data", Map.of("name", "Nuovo"))).andExpect(status().isNotFound());
        read("/api/records/search?q=" + word).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/public/forms/lead").with(anonymous())).andExpect(status().isNotFound());
        read("/api/objects").andExpect(jsonPath("$[*].key", not(hasItem("lead"))));
        read("/api/objects?all=true").andExpect(jsonPath("$[*].key", hasItem("lead")));
        read("/api/auth/me").andExpect(jsonPath("$.disabledModules", hasItem("leads")));
        askAssistant("list_objects", Map.of()).andExpect(jsonPath("$.result.content[0].text", containsString("\"contact\"")))
                .andExpect(jsonPath("$.result.content[0].text", not(containsString("\"lead\""))));
        send(post("/api/reports/run"), admin, Map.of("objectKey", "lead", "metrics", List.of(Map.of("aggregate", "COUNT"))))
                .andExpect(status().isNotFound());

        turn("leads", true).andExpect(status().isOk());

        read(url).andExpect(status().isOk());
        read("/api/records/search?q=" + word).andExpect(jsonPath("$[0].id").value(lead.getId().toString()));
        mvc.perform(get("/api/public/forms/lead").with(anonymous())).andExpect(status().isOk());
    }

    // il cliente ha già il link nella posta: spegnere il modulo riguarda chi lavora qui
    @Test
    void aQuoteLinkAlreadySentKeepsWorkingWithQuotesOff() throws Exception {
        Record quote = record("quote", admin, "number", "P-1", "status", "draft");
        String link = json.readTree(send(post("/api/quotes/" + quote.getId() + "/accept-link"), admin, Map.of())
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("url").asString();
        String signature = link.substring(link.indexOf('?'));
        String url = "/api/public/quote/" + quote.getId();

        turn("quotes", false).andExpect(status().isOk());

        read("/api/records/quote/" + quote.getId()).andExpect(status().isNotFound());
        mvc.perform(get(url + signature).with(anonymous())).andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value("P-1")).andExpect(jsonPath("$.accepted").value(false));
        mvc.perform(get(url + "/pdf" + signature).with(anonymous())).andExpect(status().isOk());
        mvc.perform(post(url + "/accept" + signature).with(anonymous())).andExpect(status().isNoContent());
        assertEquals("accepted", reload(quote).getStatus());
        mvc.perform(get(url + signature).with(anonymous())).andExpect(jsonPath("$.accepted").value(true));
    }

    @Test
    void theAssistantIsToldWhatIsOff() throws Exception {
        Record lead = record("lead", admin, "name", "Rossi");
        turn("leads", false);
        Map<String, Map<String, Object>> tools = Map.of("describe_object", Map.of("objectKey", "lead"),
                "search_records", Map.of("objectKey", "lead"), "get_record", Map.of("recordId", lead.getId().toString()));
        for (Map.Entry<String, Map<String, Object>> tool : tools.entrySet()) {
            askAssistant(tool.getKey(), tool.getValue()).andExpect(jsonPath("$.result.isError").value(true))
                    .andExpect(jsonPath("$.result.content[0].text", containsString("Richieste e trattative")));
        }
    }

    private ResultActions askAssistant(String tool, Map<String, Object> arguments) throws Exception {
        String session = send(post("/api/mcp"), admin, Map.of("id", 1, "method", "initialize"))
                .andReturn().getResponse().getHeader("Mcp-Session-Id");
        return send(post("/api/mcp").header("Mcp-Session-Id", session), admin, Map.of("id", 2, "method", "tools/call",
                "params", Map.of("name", tool, "arguments", arguments)));
    }

    @Test
    void customersAndTodayForgetWhatIsOff() throws Exception {
        String word = "zq" + UUID.randomUUID().toString().substring(0, 8);
        record("contact", admin, "name", word);
        read("/api/customers?q=" + word).andExpect(jsonPath("$.total").value(1));
        read("/api/today").andExpect(jsonPath("$.canCreate", hasItem("quote")));

        send(patch("/api/objects/contact"), admin, Map.of("isEnabled", false)).andExpect(status().isOk());
        turn("quotes", false);

        read("/api/customers?q=" + word).andExpect(jsonPath("$.total").value(0));
        read("/api/today").andExpect(jsonPath("$.canCreate", not(hasItem("quote"))))
                .andExpect(jsonPath("$.firstSteps[*].key", not(hasItem("quote"))));
    }

    @Test
    void aModuleOthersNeedIsRefusedWithTheirNames() throws Exception {
        turn("tasks", false).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MODULE_IN_USE"))
                .andExpect(jsonPath("$.params.neededBy").value("Progetti e ore"));
        assertTrue(modules.isEnabled("tasks"));

        send(put("/api/modules/tasks"), admin, Map.of("enabled", false, "cascade", true)).andExpect(status().isOk());
        assertFalse(modules.isEnabled("tasks"));
        assertFalse(modules.isEnabled("projects"));
        read("/api/time/running").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MODULE_OFF"));

        turn("projects", true).andExpect(status().isOk());
        assertTrue(modules.isEnabled("tasks"));
    }

    @Test
    void aModuleWaitingForItsPagesIsOffWithTheOneItNeedsAndIsNotListed() throws Exception {
        turn("invoices", false).andExpect(status().isOk());
        assertFalse(modules.isEnabled("accounting"));
        turn("invoices", true);
        assertTrue(modules.isEnabled("accounting"));
        read("/api/modules").andExpect(jsonPath("$[*].key", not(hasItem("accounting"))));
        turn("accounting", false).andExpect(status().isNotFound());
        turn("contacts", false).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MODULE_ALWAYS_ON"));
    }

    @Test
    void manyAtOnceAndBack() throws Exception {
        turn("documents", false);
        String body = send(put("/api/modules"), admin, Map.of("enabled",
                Map.of("tasks", false, "projects", false, "documents", true, "marketing", false)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(List.of("marketing", "projects", "tasks"), modules.disabledKeys());

        Map<String, Object> undo = Map.of("undoToken", json.readTree(body).get("undoToken").asString());
        send(post("/api/modules/undo"), admin, undo).andExpect(status().isOk());
        assertEquals(List.of("documents"), modules.disabledKeys());
        send(post("/api/modules/undo"), admin, undo).andExpect(status().isGone());

        // tutto o niente: progetti ha bisogno delle attività
        send(put("/api/modules"), admin, Map.of("enabled", Map.of("marketing", false, "tasks", false, "projects", true)))
                .andExpect(status().isConflict());
        assertEquals(List.of("documents"), modules.disabledKeys());
    }

    @Test
    void theListSaysHowManyRecordsEachModuleKeeps() throws Exception {
        long before = records(admin, "documents");
        record("document", admin, "name", "Planimetria");
        turn("documents", false);
        assertEquals(before + 1, records(admin, "documents"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE resource = 'module' "
                + "AND resource_id = 'documents' AND action = 'disable' AND actor_id = ?", Integer.class, admin.getId()));
    }

    private long records(User who, String key) throws Exception {
        String body = mvc.perform(get("/api/modules").with(as(who))).andReturn().getResponse().getContentAsString();
        for (JsonNode module : json.readTree(body)) {
            if (key.equals(module.get("key").asString())) return module.get("records").asLong();
        }
        throw new AssertionError(key + " is not listed");
    }

    @Test
    void onlyAnAdministratorSwitches() throws Exception {
        for (String role : List.of("member", "agent", "manager")) {
            User other = user(systemRole(role));
            mvc.perform(get("/api/modules").with(as(other))).andExpect(status().isForbidden());
            send(put("/api/modules/leads"), other, Map.of("enabled", false)).andExpect(status().isForbidden());
            send(put("/api/modules"), other, Map.of("enabled", Map.of("leads", false))).andExpect(status().isForbidden());
            send(post("/api/modules/undo"), other, Map.of("undoToken", "x")).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/objects?all=true").with(as(user(systemRole("member"))))).andExpect(status().isForbidden());
        assertTrue(modules.isEnabled("leads"));
    }

    @Test
    void aTypeHasItsOwnSwitchToo() throws Exception {
        String key = "boat_" + UUID.randomUUID().toString().substring(0, 8);
        send(post("/api/objects"), admin, Map.of("key", key, "label", "Barca", "pluralLabel", "Barche",
                "fields", List.of(Map.of("key", "name", "label", "Nome", "type", "TEXT")))).andExpect(status().isOk());
        String all = BuiltinModules.ALL.stream().filter(m -> !m.alwaysOn() && !m.awaited()).map(BuiltinModule::key)
                .collect(Collectors.joining("\":false,\"", "{\"enabled\":{\"", "\":false}}"));
        mvc.perform(put("/api/modules").with(as(admin)).contentType(MediaType.APPLICATION_JSON).content(all))
                .andExpect(status().isOk());
        read("/api/objects").andExpect(jsonPath("$[*].key", hasItem(key)));
        Record boat = record(key, admin, "name", "Gina");
        read("/api/records/" + key + "/" + boat.getId()).andExpect(status().isOk());

        send(patch("/api/objects/" + key), admin, Map.of("isEnabled", false)).andExpect(status().isOk());
        read("/api/records/" + key + "/" + boat.getId()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.params.module").value("Barche"));

        // le righe di un documento chiedono sempre l'IVA e i prodotti
        send(patch("/api/objects/vat_rate"), admin, Map.of("isEnabled", false)).andExpect(status().isOk());
        assertTrue(modules.isTypeEnabled("vat_rate"));
        assertTrue(modules.isTypeEnabled("product"));
    }

    @Test
    void theKeysAlreadyGivenStopWithTheirModule() throws Exception {
        String key = apiKey(role(ro("contact", PermScope.ALL)));
        String url = "/api/records/contact/" + record("contact", null, "name", "Anna").getId();
        mvc.perform(get(url).with(withKey(key))).andExpect(status().isOk());
        turn("agents", false);
        mvc.perform(get(url).with(withKey(key))).andExpect(status().isUnauthorized());
    }

    @Test
    void everyBuiltinTypeHasAKnownModuleAndEveryModuleHasItsTexts() throws Exception {
        Set<String> known = BuiltinModules.ALL.stream().map(BuiltinModule::key).collect(Collectors.toSet());
        for (String key : jdbc.queryForList("SELECT coalesce(module_key, key) FROM object_type WHERE is_system", String.class)) {
            assertTrue(known.contains(key), key);
        }
        for (BuiltinModule module : BuiltinModules.ALL) {
            assertTrue(known.containsAll(module.requires()), module.key());
            assertFalse(modules.name(module.key()).startsWith("MODULE_"), module.key());
            assertFalse(modules.about(module.key()).startsWith("MODULE_"), module.key());
        }
    }

    @Test
    void aNewInstallationIsLeftToTheGuidedStart() {
        InstallationState fresh = mock(InstallationState.class);
        when(fresh.existing()).thenReturn(false);
        JdbcTemplate untouched = mock(JdbcTemplate.class);
        new KeepModulesOn().run(untouched, fresh);
        verifyNoInteractions(untouched);
    }

    @Test
    void onlyWhoChangedOrAnOwnerUndoes() throws Exception {
        String body = turn("documents", false).andReturn().getResponse().getContentAsString();
        Map<String, Object> undo = Map.of("undoToken", json.readTree(body).get("undoToken").asString());

        send(post("/api/modules/undo"), user(systemRole("admin")), undo).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MODULE_UNDO_NOT_YOURS"));
        assertEquals(List.of("documents"), modules.disabledKeys());

        send(post("/api/modules/undo"), user(systemRole("owner")), undo).andExpect(status().isOk());
        assertEquals(List.of(), modules.disabledKeys());
    }
}
