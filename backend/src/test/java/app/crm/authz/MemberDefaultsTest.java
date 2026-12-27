package app.crm.authz;

import app.crm.config.PermissionSeeder;
import app.crm.entities.PermScope;
import app.crm.entities.Permission;
import app.crm.entities.Record;
import app.crm.entities.Role;
import app.crm.entities.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Audit 17: chi si registra da solo lavora sui propri record, non su quelli di tutti. I database nati prima si correggono
 * al primo avvio, ma solo se nessuno ha toccato i permessi del ruolo.
 */
class MemberDefaultsTest extends AbstractAuthzTest {

    private static final String FIXED = "('page','chart','workflow','user','apikey','time','campaign')";

    @Autowired private PermissionSeeder seeder;
    @Autowired private JdbcTemplate jdbc;
    private Role member;

    @BeforeEach
    void findRole() {
        member = systemRole("member");
    }

    @AfterEach
    void putBack() {
        jdbc.update("delete from permission where role_id = ?", member.getId());
        seeder.run(null);
    }

    // com'era il ruolo su un database nato prima: lettura e scrittura sui record di tutti, e nessun segno di versione
    private void databaseBornBefore() {
        jdbc.update("update permission set can_read = true, can_write = true, can_execute = false, scope = 'ALL' where role_id = ? and resource not in " + FIXED, member.getId());
        jdbc.update("update role set defaults_version = null where id = ?", member.getId());
    }

    private Permission on(String resource) {
        return permissions.findByRole_IdAndResource(member.getId(), resource).orElseThrow();
    }

    private void setScope(String resource, String scope) {
        jdbc.update("update permission set scope = ? where role_id = ? and resource = ?", scope, member.getId(), resource);
    }

    @Test
    void aMemberWorksOnTheirOwnRecords() throws Exception {
        User me = user(member);
        Record mine = record("contact", me, "firstName", "Mia", "type", "private");
        Record theirs = record("contact", user(member), "firstName", "Altrui", "type", "private");

        mvc.perform(get("/api/records/contact/{id}", mine.getId()).with(as(me))).andExpect(status().isOk());
        mvc.perform(get("/api/records/contact/{id}", theirs.getId()).with(as(me))).andExpect(status().isNotFound());
        mvc.perform(get("/api/records/contact").with(as(me))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", hasItem(mine.getId().toString())))
                .andExpect(jsonPath("$.items[*].id", not(hasItem(theirs.getId().toString()))));
        // le tabelle di servizio non hanno un proprietario: con OWN un preventivo resterebbe senza aliquote
        assertEquals(PermScope.ALL, on("vat_rate").getScope());
        assertFalse(on("vat_rate").isCanWrite());
    }

    // articoli e listini sono di tutta l'azienda: con OWN chi vende vedrebbe un catalogo vuoto
    private void assertTheCatalogueIsShared() {
        for (String resource : List.of("product", "price_book", "price_book_item")) {
            assertEquals(PermScope.ALL, on(resource).getScope(), resource);
            assertTrue(on(resource).isCanRead() && on(resource).isCanWrite(), resource);
        }
    }

    @Test
    void theCatalogueIsSharedOnANewDatabase() {
        jdbc.update("delete from permission where role_id = ?", member.getId());
        seeder.run(null);
        assertTheCatalogueIsShared();
    }

    @Test
    void anUntouchedDatabaseIsCorrectedOnce() {
        databaseBornBefore();
        seeder.run(null);
        assertEquals(PermScope.OWN, on("contact").getScope());
        assertEquals(PermScope.OWN, on("invoice").getScope());
        assertFalse(on("payment_method").isCanWrite());
        assertTheCatalogueIsShared();

        // dopo, decide l'amministratore: anche rimettere tutto com'era
        databaseBornBefore();
        jdbc.update("update role set defaults_version = 1 where id = ?", member.getId());
        seeder.run(null);
        assertEquals(PermScope.ALL, on("contact").getScope());
    }

    @Test
    void aCustomisedRoleIsLeftAlone() {
        databaseBornBefore();
        setScope("invoice", "OWN");
        seeder.run(null);
        assertEquals(PermScope.ALL, on("contact").getScope());
        assertEquals(PermScope.OWN, on("invoice").getScope());

        // e resta fuori anche dagli avvii successivi, qualunque cosa diventi
        setScope("invoice", "ALL");
        seeder.run(null);
        assertEquals(PermScope.ALL, on("contact").getScope());
    }
}
