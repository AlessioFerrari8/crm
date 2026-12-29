package app.crm.config.migration;

import app.crm.BackendApplication;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.Container;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// L'aggiornamento di un'installazione vera: il database della versione prima (upgrade/before.sql) con dentro il lavoro di
// un utente (upgrade/user-data.sql). Il programma ci parte sopra una volta e si guarda tutto, poi riparte e non deve
// cambiare più niente. Chi aggiunge una migrazione aggiunge qui il suo caso
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class UpgradeTest {

    private final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    private JdbcTemplate jdbc;

    @BeforeAll
    void upgrade() throws Exception {
        postgres.start();
        load("upgrade/before.sql");
        load("upgrade/user-data.sql");
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        assertTrue(checks().contains("field_def_type_check"), "the old database must have the generated checks");
        startAndStop();
    }

    @AfterAll
    void stop() {
        postgres.stop();
    }

    @Test
    void enumColumnsAcceptNewValues() {
        assertEquals(List.of("record_title_check"), checks());
        jdbc.update("UPDATE page SET type = 'CALENDAR' WHERE key = 'task:list'");
        jdbc.update("UPDATE page SET type = 'LIST' WHERE key = 'task:list'");
    }

    @Test
    void contactsAreTitledWithTheFullNameOnlyIfTheTitleWasDerived() {
        assertEquals("Mario Rossi", title(1));
        assertEquals("Dott.ssa Bianchi", title(2));
        assertEquals("Anna", title(3));
        assertEquals("Ugo Verdi", title(4));
    }

    @Test
    void statusIsTheSameInTheColumnAndInTheData() {
        assertStatus(11, "status", "open");
        assertStatus(12, "status", "closed");
        assertStatus(13, "status", "pending");
        assertStatus(15, "stage", "won");
        assertStatus(21, "status", "accepted");
        // fuori dall'elenco: in data non ci va, bloccherebbe ogni salvataggio
        assertEquals("boh", text("SELECT status FROM record WHERE id = ?::uuid", id(14)));
        assertFalse(data(14).contains("boh"));
    }

    @Test
    void brokenRevisionsAreDraftsAgain() {
        assertStatus(22, "status", "superseded");
        assertStatus(23, "status", "draft");
        assertFalse(data(23).contains("accept"));
        assertFalse(data(23).contains("sentAt"));
        assertTrue(data(23).contains("previousVersion"));
        // già mandata: il link che il cliente ha in mano resta valido
        assertStatus(24, "status", "sent");
        assertTrue(data(24).contains("abc"));
    }

    @Test
    void invoiceTotalIsFilledOnlyWhenMissing() {
        assertEquals("250.5", text("SELECT data ->> 'total' FROM record WHERE id = ?::uuid", id(31)));
        assertEquals("122", text("SELECT data ->> 'total' FROM record WHERE id = ?::uuid", id(32)));
    }

    @Test
    void customerWorkflowsAreOffUnlessTheUserChangedThem() {
        assertEquals(List.of("contact-welcome", "opportunity-won", "subscription-renewal"),
                jdbc.queryForList("SELECT seed_key FROM workflow WHERE NOT is_active ORDER BY 1", String.class));
        assertTrue(active("quote-accepted"));
    }

    @Test
    void theContractRenewalIsOnAgainAndKnowsItsOldReminders() {
        assertTrue(active("contract-expiring"));
        // l'aveva spento l'utente
        assertFalse(active("subscription-renewal"));
        assertEquals("2027-03-10", text("SELECT data ->> 'sourceDue' FROM record WHERE id = ?::uuid", id(41)));
        assertEquals(text("SELECT id::text FROM workflow WHERE seed_key = ?", "contract-expiring"),
                text("SELECT data ->> 'sourceWorkflow' FROM record WHERE id = ?::uuid", id(41)));
    }

    @Test
    void aRenewalLeftOffSaysItCanBeSwitchedOnAgain() {
        assertEquals("WORKFLOW_RENEWAL_OFF", text("SELECT off_code FROM workflow WHERE seed_key = ?", "subscription-renewal"));
        assertEquals(1, count("SELECT count(*) FROM workflow WHERE off_code IS NOT NULL"));
    }

    @Test
    void onlyInvoicesAlreadySentBecomeOverdue() {
        String conditions = text("SELECT conditions::text FROM workflow WHERE seed_key = ?", "invoice-overdue");
        assertTrue(conditions.contains("sent"), conditions);
        assertFalse(conditions.contains("paid"), conditions);
        assertTrue(active("invoice-overdue"));
    }

    @Test
    void startingValuesArriveEvenOnRenamedFields() {
        assertEquals("\"private\"", field("contact", "type", "default_value"));
        assertEquals("Tipologia", field("contact", "type", "label"));
        assertEquals("\"draft\"", field("quote", "status", "default_value"));
        assertEquals("\"TD01\"", field("invoice", "documentType", "default_value"));
        assertEquals("\"medium\"", field("task", "priority", "default_value"));
    }

    @Test
    void whoAlreadyWorkedKeepsEveryModuleAndSkipsTheGuidedStart() {
        assertEquals("23/23", text("SELECT count(*) FILTER (WHERE enabled) || '/' || count(*) FROM module WHERE source = ?", "builtin"));
        assertEquals("true", text("SELECT (setup_done_at IS NOT NULL)::text FROM workspace WHERE onboarded = ?::boolean", "true"));
        // il modulo di un tipo lo decide il programma
        assertEquals("service", text("SELECT module_key FROM object_type WHERE key = ?", "asset"));
    }

    @Test
    void theAgentNoLongerWritesPages() {
        String write = "SELECT p.can_write::text FROM permission p JOIN role r ON r.id = p.role_id "
                + "WHERE r.key = 'agent' AND p.resource = ?";
        assertEquals("false", text(write, "page"));
        assertEquals("true", text(write, "invoice"));
    }

    @Test
    void repeatedNotificationsKeepOnlyTheNewest() {
        // per la prima serie resta la 3, l'ultima arrivata; le altre si distinguono per link, testo o utente
        assertEquals(List.of(id(3), id(4), id(5), id(6), id(8)),
                jdbc.queryForList("SELECT id::text FROM notification ORDER BY id", String.class));
    }

    @Test
    void aConfiguredWorkspaceMeansAnExistingInstallation() {
        assertTrue(new InstallationState(jdbc).existing());
    }

    @Test
    void renamedAndDeletedItemsDoNotComeBack() {
        assertEquals("true", text("SELECT is_active::text FROM workflow WHERE name = ?", "Urgenze al capo"));
        assertEquals(0, count("SELECT count(*) FROM workflow WHERE name IN "
                + "('Ticket urgente → escalation', 'Opportunità persa → analisi')"));
        assertEquals(0, count("SELECT count(*) FROM report WHERE title = 'LEAD - Per fonte'"));
        assertEquals(0, count("SELECT count(*) FROM record WHERE title IN ('Carta di credito', 'IVA 22%')"));
        assertEquals(0, count("SELECT count(*) FROM field_def f JOIN object_type t ON t.id = f.object_type_id "
                + "WHERE t.key = 'company' AND f.key = 'industry'"));
        assertEquals("Trattativa", text("SELECT label FROM object_type WHERE key = ?", "opportunity"));
    }

    @Test
    void seededFieldsImproveOnlyIfUntouched() {
        assertEquals("Tutto il giorno", field("calendar_event", "allDay", "label"));
        assertEquals("true", field("invoice", "amount", "is_hidden"));
        assertEquals("true", field("quote", "total", "is_readonly"));
        assertEquals("Indirizzo", field("company", "city", "section"));
        // rinominato dall'utente: resta com'era in tutto
        assertEquals("Partita IVA", field("company", "vat", "label"));
        assertEquals(null, field("company", "vat", "section"));
        // ha spento una colonna: le altre restano come le ha lasciate
        assertEquals("true", field("ticket", "threadKey", "show_in_list"));
        assertEquals("false", field("ticket", "priority", "show_in_list"));
        // di serie, invece, un elenco sta in uno schermo
        assertTrue(count("SELECT count(*) FROM field_def f JOIN object_type t ON t.id = f.object_type_id "
                + "WHERE t.key = 'quote' AND f.show_in_list") <= 7);
    }

    @Test
    void quoteStatusGainsSupersededAndKeepsTheUsersLabels() {
        String options = field("quote", "status", "options");
        assertTrue(options.contains("superseded"));
        assertTrue(options.contains("Dal cliente"));
    }

    @Test
    void originTellsTheUsersThingsFromTheSeededOnes() {
        assertEquals("custom", text("SELECT origin FROM object_type WHERE key = ?", "boat"));
        assertEquals("builtin", text("SELECT origin FROM object_type WHERE key = ?", "contact"));
        assertEquals("custom", field("contact", "nickname", "origin"));
        assertEquals("builtin", field("contact", "firstName", "origin"));
        assertEquals("customers", text("SELECT nav_group FROM object_type WHERE key = ?", "contact"));
    }

    @Test
    void newFieldsArriveAndTheUsersPageStays() {
        assertEquals("RELATION", field("task", "company", "type"));
        assertEquals("PHONE", field("contact", "mobile", "type"));
        assertEquals("LONGTEXT", field("company", "notes", "type"));
        assertEquals("USER", field("calendar_event", "assignee", "type"));
        assertEquals("true", field("reminder", "sourceId", "is_hidden"));
        assertEquals("{\"columns\": [\"lastName\"]}", text("SELECT layout::text FROM page WHERE key = ?", "contact:list"));
        assertEquals(List.of("contact:list"), jdbc.queryForList(
                "SELECT p.key FROM page p JOIN object_type t ON t.id = p.object_type_id "
                        + "WHERE p.customized AND t.key <> 'opportunity'", String.class));
    }

    @Test
    void activitiesArriveWithTheirPermissionsAndIndexes() {
        assertEquals("OWN", text("SELECT p.scope FROM permission p JOIN role r ON r.id = p.role_id "
                + "WHERE p.resource = 'activity' AND r.key = ?", "member"));
        assertEquals(List.of("idx_activity_link_record", "idx_activity_occurred", "idx_audit_log_record", "idx_file_object_activity", "idx_file_object_record", "uq_activity_event"),
                jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE indexname IN ('idx_activity_link_record', 'idx_activity_occurred', 'idx_audit_log_record', "
                        + "'idx_file_object_activity', 'idx_file_object_record', 'uq_activity_event') ORDER BY 1", String.class));
    }

    @Test
    void nothingChangesAtTheNextStart() {
        // e nemmeno quello che l'utente fa dopo l'aggiornamento
        jdbc.update("UPDATE workflow SET is_active = true WHERE seed_key = 'contact-welcome'");
        jdbc.update("DELETE FROM field_def WHERE key = 'mobile'");
        jdbc.update("UPDATE record SET title = 'Mario' WHERE id = ?::uuid", id(1));
        try {
            Map<String, String> before = snapshot();
            startAndStop();
            assertEquals(before, snapshot());
        } finally {
            jdbc.update("UPDATE workflow SET is_active = false WHERE seed_key = 'contact-welcome'");
            jdbc.update("UPDATE record SET title = 'Mario Rossi' WHERE id = ?::uuid", id(1));
        }
    }

    private void startAndStop() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(BackendApplication.class)
                .profiles("test")
                .run("--spring.jpa.hibernate.ddl-auto=update", "--server.port=0",
                        "--spring.datasource.url=" + postgres.getJdbcUrl(),
                        "--spring.datasource.username=" + postgres.getUsername(),
                        "--spring.datasource.password=" + postgres.getPassword())) {
            assertTrue(context.isRunning());
        }
    }

    // impronta di ogni tabella
    private Map<String, String> snapshot() {
        Map<String, String> tables = new TreeMap<>();
        jdbc.queryForList("SELECT tablename FROM pg_tables WHERE schemaname = 'public'", String.class)
                .forEach(t -> tables.put(t, jdbc.queryForObject("SELECT count(*) || ' ' || coalesce(md5(string_agg(x::text, '|' "
                        + "ORDER BY x::text)), '') FROM \"" + t + "\" x", String.class)));
        return tables;
    }

    private void load(String script) throws Exception {
        postgres.copyFileToContainer(MountableFile.forClasspathResource(script), "/tmp/script.sql");
        Container.ExecResult result = postgres.execInContainer("psql", "-q", "-v", "ON_ERROR_STOP=1",
                "-U", postgres.getUsername(), "-d", postgres.getDatabaseName(), "-f", "/tmp/script.sql");
        assertEquals(0, result.getExitCode(), result.getStderr());
    }

    private List<String> checks() {
        return jdbc.queryForList("SELECT conname FROM pg_constraint "
                + "WHERE contype = 'c' AND conrelid <> 0 AND connamespace = 'public'::regnamespace", String.class);
    }

    private void assertStatus(int record, String field, String expected) {
        assertEquals(expected, text("SELECT status FROM record WHERE id = ?::uuid", id(record)));
        assertEquals(expected, jdbc.queryForObject("SELECT data ->> ? FROM record WHERE id = ?::uuid",
                String.class, field, id(record)));
    }

    private boolean active(String seedKey) {
        return Boolean.parseBoolean(text("SELECT is_active::text FROM workflow WHERE seed_key = ?", seedKey));
    }

    private String field(String type, String key, String column) {
        return jdbc.queryForObject("SELECT f." + column + "::text FROM field_def f "
                + "JOIN object_type t ON t.id = f.object_type_id WHERE t.key = ? AND f.key = ?", String.class, type, key);
    }

    private String title(int record) {
        return text("SELECT title FROM record WHERE id = ?::uuid", id(record));
    }

    private String data(int record) {
        return text("SELECT data::text FROM record WHERE id = ?::uuid", id(record));
    }

    private String text(String sql, String arg) {
        return jdbc.queryForObject(sql, String.class, arg);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    private static String id(int n) {
        return "00000000-0000-0000-0000-%012d".formatted(n);
    }
}
