package app.crm.modules;

import app.crm.authz.AbstractAuthzTest;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.entities.Workspace;
import app.crm.repositories.WorkspaceRepository;
import app.crm.services.ItalianVat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// La configurazione guidata e "Semplifica il menu". Il database è condiviso con le altre classi: si lavora su
// un'azienda nuova, con i record degli altri nel cestino, e alla fine si rimette tutto com'era
class SetupTest extends AbstractAuthzTest {

    @Autowired private WorkspaceRepository workspaces;
    @Autowired private AppModuleRepository rows;
    @Autowired private ModuleService modules;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;

    private List<Workspace> before;
    private List<Map<String, Object>> names;
    private List<UUID> hidden;
    private User owner;

    @BeforeEach
    void aNewCompany() {
        before = workspaces.findAll();
        workspaces.deleteAll();
        names = jdbc.queryForList("SELECT key, label, plural_label, labels::text AS labels FROM object_type");
        hidden = jdbc.queryForList("UPDATE record SET is_deleted = true WHERE is_deleted = false RETURNING id", UUID.class);
        owner = user(systemRole("owner"));
        jdbc.update("DELETE FROM document_sequence WHERE object_key = 'invoice'");
        company(true);
    }

    @AfterEach
    void putBack() {
        workspaces.deleteAll();
        for (Workspace w : before) {
            w.setId(null);
            workspaces.save(w);
        }
        for (Map<String, Object> t : names) {
            jdbc.update("UPDATE object_type SET label = ?, plural_label = ?, labels = ?::jsonb WHERE key = ?",
                    t.get("label"), t.get("plural_label"), t.get("labels"), t.get("key"));
        }
        hidden.forEach(id -> jdbc.update("UPDATE record SET is_deleted = false WHERE id = ?", id));
        rows.deleteAll();
        modules.refresh();
    }

    private void company(boolean fresh) {
        workspaces.deleteAll();
        Workspace workspace = new Workspace();
        workspace.setName("Ditta di prova");
        workspace.setOnboarded(true);
        workspace.setNewInstallation(fresh);
        workspace.setSetupDoneAt(fresh ? null : Instant.now());
        workspaces.save(workspace);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return send(request, owner, body);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, User who, Object body) throws Exception {
        return mvc.perform(request.with(as(who)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions me() throws Exception {
        return mvc.perform(get("/api/auth/me").with(as(owner))).andExpect(status().isOk());
    }

    private JsonNode body(ResultActions answer) throws Exception {
        return json.readTree(answer.andReturn().getResponse().getContentAsString());
    }

    private static List<String> ids(JsonNode entries) {
        List<String> ids = new ArrayList<>();
        entries.forEach(e -> ids.add(e.get("id").asString()));
        return ids;
    }

    static Stream<Arguments> everyTradeAndAnswer() {
        return TradePresets.ALL.stream().flatMap(t -> Stream.of("yes", "no")
                .flatMap(invoicing -> Stream.of(true, false).map(stock -> Arguments.of(t.key(), invoicing, stock))));
    }

    @ParameterizedTest
    @MethodSource("everyTradeAndAnswer")
    void theMenuIsShortAndTheLinesOfADocumentCanBeWritten(String trade, String invoicing, boolean stock) throws Exception {
        Map<String, Object> answers = Map.of("trade", trade, "invoicing", invoicing, "stock", stock);
        JsonNode proposal = body(send(post("/api/setup/proposal"), answers).andExpect(status().isOk()));
        send(post("/api/setup"), answers).andExpect(status().isOk());

        JsonNode menu = body(me()).get("menu");
        assertEquals(proposal.get("menu"), menu);
        List<String> first = ids(menu.get("first"));
        List<String> all = new ArrayList<>(first);
        all.addAll(ids(menu.get("other")));
        assertEquals("home", first.getFirst());
        assertTrue(first.size() <= 7, first.toString());
        assertEquals(new HashSet<>(all).size(), all.size(), all.toString());
        assertTrue(all.containsAll(List.of("customers", "contact", "company", "task", "calendar", "reports")));
        assertFalse(all.contains("project_task"));
        // uno studio fattura con cassa e ritenuta, che non ci sono ancora
        assertEquals(invoicing.equals("yes") && !trade.equals("studio"), first.contains("invoice"));
        assertEquals(stock, all.contains("delivery_note"));
        assertEquals(all.contains("quote") || all.contains("invoice") || stock, all.contains("product"));

        UUID vat = record("vat_rate", null, "name", "22%", "rate", 22).getId();
        UUID product = record("product", owner, "name", "Viti").getId();
        for (String type : List.of("vat_rate", "product")) {
            mvc.perform(get("/api/records/" + type).with(as(owner))).andExpect(status().isOk());
        }
        for (String type : List.of("quote", "invoice")) {
            if (!all.contains(type)) continue;
            Record document = record(type, owner, "number", "P-" + UUID.randomUUID());
            send(put("/api/records/" + document.getId() + "/lines"), List.of(Map.of("kind", "PRODUCT", "productId", product,
                    "description", "Viti", "quantity", 2, "unitPrice", 10,
                    "discountType", "PERCENT", "discountValue", 0, "vatRateId", vat)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void aNewInstallationSaysSoAndHasAShortMenuFromTheStart() throws Exception {
        me().andExpect(jsonPath("$.installation.fresh").value(true))
                .andExpect(jsonPath("$.installation.setupDone").value(false))
                .andExpect(jsonPath("$.menu.first[*].id", contains("home", "customers", "opportunity", "quote",
                        "invoice", "task", "calendar")));
        company(false);
        me().andExpect(jsonPath("$.installation.fresh").value(false))
                .andExpect(jsonPath("$.installation.setupDone").value(true))
                .andExpect(jsonPath("$.menu").value(nullValue()));
    }

    @Test
    void theAnswersCanComeInPiecesUntilTheTradeIsChosen() throws Exception {
        send(post("/api/setup"), Map.of("company", Map.of("name", "Rossi Impianti", "vatNumber", "0074 3110 157",
                "city", "Trento"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(false))
                .andExpect(jsonPath("$.company.vatNumber").value("IT00743110157"))
                .andExpect(jsonPath("$.company.fiscalRegime").value("RF01"))
                .andExpect(jsonPath("$.trades.length()").value(7))
                .andExpect(jsonPath("$.sampleData").value(false));

        // le fatture degli altri test contano anche loro
        JsonNode numbering = body(mvc.perform(get("/api/setup").with(as(owner)))).get("invoiceNumbering");
        int last = numbering.get("lastUsed").asInt(0) + 41;
        send(post("/api/setup"), Map.of("trade", "installers", "invoicing", "yes", "stock", false, "lastInvoice", last))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(true))
                .andExpect(jsonPath("$.invoiceNumbering.example").value("FT%d-%04d".formatted(LocalDate.now().getYear(), last + 1)));
        mvc.perform(get("/api/objects").with(as(owner)).header("Accept-Language", "en"))
                .andExpect(jsonPath("$[?(@.key == 'visit_report')].pluralLabel", contains("Jobs")));
        me().andExpect(jsonPath("$.menu.first[*].name", hasItems("Interventi", "Impianti")))
                .andExpect(jsonPath("$.installation.trade").value("installers"))
                .andExpect(jsonPath("$.disabledModules", hasItems("leads", "documents", "accounting", "cards_sync")))
                .andExpect(jsonPath("$.disabledModules", not(hasItem("payments"))));

        send(post("/api/setup"), Map.of("trade", "shop")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETUP_DONE"));
        assertEquals("installers", workspaces.findAll().getFirst().getTrade());
    }

    @Test
    void theModulesTickedByHandWinAndBringWhatTheyNeed() throws Exception {
        send(post("/api/setup"), Map.of("trade", "gym", "modules", List.of("projects"))).andExpect(status().isOk());
        assertTrue(modules.isEnabled("projects") && modules.isEnabled("tasks"));
        assertFalse(modules.isEnabled("contracts") || modules.isEnabled("reports"));
    }

    @Test
    void aWrongAnswerWritesNothing() throws Exception {
        record("invoice", owner, "number", "FT" + LocalDate.now().getYear() + "-0050");
        send(post("/api/setup"), Map.of("company", Map.of("name", "Altra"), "trade", "shop", "lastInvoice", 41))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NUMBERING_USED"));
        send(post("/api/setup"), Map.of("company", Map.of("name", "Altra", "vatNumber", "00743110158"), "trade", "shop"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SETUP_VAT_INVALID"));
        send(post("/api/setup"), Map.of("company", Map.of("name", "Altra"), "trade", "farm"))
                .andExpect(status().isBadRequest());
        send(post("/api/setup"), Map.of("company", Map.of("name", "Altra"), "trade", "shop", "modules", List.of("nope")))
                .andExpect(status().isNotFound());
        Workspace workspace = workspaces.findAll().getFirst();
        assertEquals("Ditta di prova", workspace.getName());
        assertNull(workspace.getSetupDoneAt());
        assertTrue(rows.findAll().isEmpty());
    }

    @Test
    void onlyTheOwnerSetsUp() throws Exception {
        for (String role : List.of("admin", "manager", "member")) {
            User other = user(systemRole(role));
            mvc.perform(get("/api/setup").with(as(other))).andExpect(status().isForbidden());
            for (String path : List.of("", "/proposal", "/simplify")) {
                send(post("/api/setup" + path), other, Map.of("trade", "shop")).andExpect(status().isForbidden());
            }
            send(post("/api/setup/undo"), other, Map.of("undoToken", "x")).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/setup").header("X-Api-Key", apiKey(systemRole("owner")))).andExpect(status().isForbidden());
    }

    @Test
    void simplifyKeepsWhatIsUsedAndIsUndoneCompletely() throws Exception {
        company(false);
        record("ticket", owner, "subject", "Caldaia ferma");
        JsonNode proposal = body(send(post("/api/setup/proposal"), Map.of("trade", "workshop", "invoicing", "no", "stock", false)));
        List<String> on = new ArrayList<>();
        proposal.get("on").forEach(k -> on.add(k.asString()));
        assertTrue(on.containsAll(List.of("support", "service", "quotes", "tasks")), on.toString());
        assertFalse(on.contains("contracts") || on.contains("invoices"), on.toString());
        assertEquals("Veicoli", proposal.get("names").get(0).get("after").get("many").asString());
        assertFalse(proposal.get("names").get(0).get("custom").asBoolean());
        String oldName = proposal.get("names").get(0).get("before").get("many").asString();

        String token = body(send(post("/api/setup/simplify"), Map.of("trade", "workshop", "modules", on, "names", true))
                .andExpect(status().isOk())).get("undoToken").asString();
        me().andExpect(jsonPath("$.menu.first[*].id", contains("home", "customers", "asset", "visit_report", "quote", "task")))
                .andExpect(jsonPath("$.menu.first[2].name").value("Veicoli"))
                .andExpect(jsonPath("$.disabledModules", hasItem("contracts")));

        send(post("/api/setup/undo"), Map.of("undoToken", "x")).andExpect(status().isGone());
        send(post("/api/setup/undo"), Map.of("undoToken", token)).andExpect(status().isNoContent());
        me().andExpect(jsonPath("$.menu").value(nullValue())).andExpect(jsonPath("$.disabledModules.length()").value(0));
        mvc.perform(get("/api/objects").with(as(owner)))
                .andExpect(jsonPath("$[?(@.key == 'asset')].pluralLabel", contains(oldName)));
        send(post("/api/setup/undo"), Map.of("undoToken", token)).andExpect(status().isGone());
    }

    @Test
    void simplifyKeepsInvoicesWhenTheirNumberingIsSet() throws Exception {
        company(false);
        jdbc.update("INSERT INTO document_sequence (id, object_key, year, counter) VALUES (gen_random_uuid(), 'invoice', ?, 41)",
                LocalDate.now().getYear());
        send(post("/api/setup/proposal"), Map.of("trade", "workshop", "invoicing", "no", "stock", false))
                .andExpect(jsonPath("$.on", hasItem("invoices")));
    }

    @Test
    void simplifyRenamesOnlyTheTypesTickedByHand() throws Exception {
        company(false);
        send(patch("/api/objects/visit_report"), Map.of("label", "Uscita", "pluralLabel", "Uscite"))
                .andExpect(status().isOk());
        JsonNode proposal = body(send(post("/api/setup/proposal"), Map.of("trade", "installers")));
        Map<String, JsonNode> names = new java.util.HashMap<>();
        proposal.get("names").forEach(n -> names.put(n.get("type").asString(), n));
        assertTrue(names.get("visit_report").get("custom").asBoolean());
        assertFalse(names.get("asset").get("custom").asBoolean());
        assertEquals("Uscite", names.get("visit_report").get("before").get("many").asString());
        assertEquals("Interventi", names.get("visit_report").get("after").get("many").asString());

        send(post("/api/setup/simplify"), Map.of("trade", "installers", "names", true, "renameTypes", List.of("contact")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SETUP_TYPE_UNKNOWN"));

        String token = body(send(post("/api/setup/simplify"),
                Map.of("trade", "installers", "names", true, "renameTypes", List.of("asset")))
                .andExpect(status().isOk())).get("undoToken").asString();
        mvc.perform(get("/api/objects").with(as(owner)))
                .andExpect(jsonPath("$[?(@.key == 'asset')].pluralLabel", contains("Impianti")))
                .andExpect(jsonPath("$[?(@.key == 'visit_report')].pluralLabel", contains("Uscite")));

        send(post("/api/setup/undo"), Map.of("undoToken", token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/objects").with(as(owner)))
                .andExpect(jsonPath("$[?(@.key == 'asset')].pluralLabel", contains("Asset")))
                .andExpect(jsonPath("$[?(@.key == 'visit_report')].pluralLabel", contains("Uscite")));
    }

    @Test
    void aNameOfAnotherTradeIsNotChosenByHand() throws Exception {
        company(false);
        send(post("/api/setup/simplify"), Map.of("trade", "workshop", "names", true)).andExpect(status().isOk());
        JsonNode proposal = body(send(post("/api/setup/proposal"), Map.of("trade", "installers")));
        Map<String, JsonNode> names = new java.util.HashMap<>();
        proposal.get("names").forEach(n -> names.put(n.get("type").asString(), n));
        assertFalse(names.get("asset").get("custom").asBoolean());
        assertEquals("Veicoli", names.get("asset").get("before").get("many").asString());
        assertFalse(names.get("visit_report").get("custom").asBoolean());
        assertEquals("Lavorazioni", names.get("visit_report").get("before").get("many").asString());

        JsonNode english = body(mvc.perform(post("/api/setup/proposal").with(as(owner))
                        .header("Accept-Language", "en").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("trade", "installers"))))
                .andExpect(status().isOk()));
        Map<String, JsonNode> inEnglish = new java.util.HashMap<>();
        english.get("names").forEach(n -> inEnglish.put(n.get("type").asString(), n));
        assertFalse(inEnglish.get("asset").get("custom").asBoolean());
        assertEquals("Vehicles", inEnglish.get("asset").get("before").get("many").asString());
        assertFalse(inEnglish.get("visit_report").get("custom").asBoolean());

        send(patch("/api/objects/asset"), Map.of("label", "Mezzo", "pluralLabel", "Mezzi")).andExpect(status().isOk());
        JsonNode changed = body(send(post("/api/setup/proposal"), Map.of("trade", "installers")));
        changed.get("names").forEach(n -> {
            if ("asset".equals(n.get("type").asString())) assertTrue(n.get("custom").asBoolean());
        });
    }

    @Test
    void anEntryMovesBetweenTheTwoLevels() throws Exception {
        send(put("/api/menu/contact"), Map.of("first", true)).andExpect(status().isOk())
                .andExpect(jsonPath("$.first[7].id").value("contact"));
        send(put("/api/menu/quote"), Map.of("first", false)).andExpect(status().isOk());
        me().andExpect(jsonPath("$.menu.first[*].id", contains("home", "customers", "opportunity", "invoice", "task",
                        "calendar", "contact")))
                .andExpect(jsonPath("$.menu.other[*].id", hasItem("quote")));
        send(put("/api/menu/home"), Map.of("first", false)).andExpect(status().isNotFound());
        send(put("/api/menu/contact"), user(systemRole("member")), Map.of("first", false)).andExpect(status().isForbidden());
        company(false);
        send(put("/api/menu/contact"), Map.of("first", true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MENU_NOT_SIMPLE"));
    }

    @Test
    void theFirstStepsInviteTheOwnerAndCanBeHiddenForGood() throws Exception {
        assertEquals(Set.of("setup"), invitations(owner));
        assertEquals(Set.of(), invitations(user(systemRole("admin"))));
        send(post("/api/setup"), Map.of("trade", "shop")).andExpect(status().isOk());
        assertEquals(Set.of(), invitations(owner));

        company(false);
        assertEquals(Set.of("simplify"), invitations(owner));
        send(post("/api/today/steps/simplify/hide"), user(systemRole("member")), Map.of()).andExpect(status().isForbidden());
        send(post("/api/today/steps/nope/hide"), Map.of()).andExpect(status().isNotFound());
        send(post("/api/today/steps/simplify/hide"), Map.of()).andExpect(status().isNoContent());
        assertEquals(Set.of(), invitations(owner));
    }

    private Set<String> invitations(User who) throws Exception {
        JsonNode steps = body(mvc.perform(get("/api/today").with(as(who)))).get("firstSteps");
        Set<String> keys = new HashSet<>();
        steps.forEach(step -> keys.add(step.get("key").asString()));
        return keys.stream().filter(Set.of("setup", "simplify")::contains).collect(Collectors.toSet());
    }

    @Test
    void aVatNumberIsCheckedOnlyInItsDigits() {
        assertEquals("IT00743110157", ItalianVat.normalize("IT 00743110157"));
        assertNull(ItalianVat.normalize("00743110158"));
        assertNull(ItalianVat.normalize("0074311015"));
        assertNull(ItalianVat.normalize("00000000000"));
    }

    @Test
    void twoSwitchesAtTheSameTimeBothAnswer() throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 5; i++) {
                rows.deleteAll();
                modules.refresh();
                List<Future<Integer>> answers = new ArrayList<>();
                for (int n = 0; n < 2; n++) {
                    answers.add(pool.submit(() -> send(put("/api/modules/documents"),
                            Map.of("enabled", false)).andReturn().getResponse().getStatus()));
                }
                for (Future<Integer> answer : answers) assertEquals(200, answer.get());
                assertFalse(modules.isEnabled("documents"));
            }
        }
    }
}
