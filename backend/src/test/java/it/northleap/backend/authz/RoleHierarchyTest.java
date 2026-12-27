package it.northleap.backend.authz;

import com.jayway.jsonpath.JsonPath;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Permission;
import it.northleap.backend.entities.Role;
import it.northleap.backend.entities.User;
import it.northleap.backend.security.Actor;
import it.northleap.backend.services.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Audit 7: chi gestisce gli utenti non può diventare, né creare, qualcuno più potente di lui. */
class RoleHierarchyTest extends AbstractAuthzTest {

    @Autowired private UserService userService;
    @Autowired private JdbcTemplate jdbc;

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, RequestPostProcessor who, String json) throws Exception {
        return mvc.perform(request.with(who).contentType(MediaType.APPLICATION_JSON).content(json)).andReturn().getResponse();
    }

    private int invite(RequestPostProcessor who, String roleKey) throws Exception {
        return send(post("/api/users/invite"), who, "{\"email\":\"%s\",\"roleKey\":\"%s\"}".formatted(newEmail(), roleKey)).getStatus();
    }

    private static String newEmail() {
        return "n" + UUID.randomUUID().toString().replace("-", "") + "@test.com";
    }

    private Set<String> rolesOf(User user) {
        return userRoles.findByUser_Id(user.getId()).stream()
                .map(ur -> roles.findById(ur.getId().getRoleId()).orElseThrow().getKey()).collect(Collectors.toSet());
    }

    private static String setRoles(String... keys) {
        return "{\"roleKeys\":[%s]}".formatted(java.util.Arrays.stream(keys).map(k -> "\"" + k + "\"").collect(Collectors.joining(",")));
    }

    @Test
    void aManagerCannotReachOwnerOrAdmin() throws Exception {
        User manager = user(systemRole("manager"));
        User owner = user(systemRole("owner"));
        String ownerHash = users.findById(owner.getId()).orElseThrow().getPasswordHash();
        RequestPostProcessor who = as(manager);

        assertEquals(403, invite(who, "owner"));
        assertEquals(403, invite(who, "admin"));
        assertEquals(403, send(patch("/api/users/{id}", manager.getId()), as(manager), setRoles("owner")).getStatus());
        assertEquals(403, send(patch("/api/users/{id}", owner.getId()), as(manager), setRoles("viewer")).getStatus());
        assertEquals(403, send(patch("/api/users/{id}", owner.getId()), as(manager), "{\"isActive\":false}").getStatus());
        assertEquals(403, send(patch("/api/users/{id}/password", owner.getId()), as(manager), "{\"password\":\"Nuova123!\"}").getStatus());
        assertEquals(403, send(delete("/api/users/{id}", owner.getId()), as(manager), "").getStatus());

        assertEquals(Set.of("manager"), rolesOf(manager));
        assertEquals(Set.of("owner"), rolesOf(owner));
        User after = users.findById(owner.getId()).orElseThrow();
        assertTrue(after.isActive());
        assertEquals(ownerHash, after.getPasswordHash());
    }

    @Test
    void atOrBelowYourLevelStillWorks() throws Exception {
        User manager = user(systemRole("manager"));
        User agent = user(systemRole("agent"));

        assertEquals(200, invite(as(manager), "agent"));
        assertEquals(200, invite(as(manager), "manager"));
        assertEquals(204, send(patch("/api/users/{id}", agent.getId()), as(manager), setRoles("viewer")).getStatus());
        assertEquals(204, send(patch("/api/users/{id}/password", agent.getId()), as(manager), "{\"password\":\"Nuova123!\"}").getStatus());
        assertEquals(204, send(delete("/api/users/{id}", agent.getId()), as(manager), "").getStatus());

        User owner = user(systemRole("owner"));
        assertEquals(200, invite(as(owner), "owner"));
        assertEquals(204, send(patch("/api/users/{id}", manager.getId()), as(owner), setRoles("admin")).getStatus());
    }

    @Test
    void customRolesAreJudgedByTheirPermissions() throws Exception {
        User hr = user(role(rw("user", PermScope.ALL), rw("contact", PermScope.OWN)));
        User colleague = user(role(ro("contact", PermScope.OWN)));
        Role wider = role(ro("contact", PermScope.ALL));
        Role other = role(ro("invoice", PermScope.OWN));
        Role inside = role(rw("contact", PermScope.OWN));

        assertEquals(403, send(patch("/api/users/{id}", colleague.getId()), as(hr), setRoles(wider.getKey())).getStatus());
        assertEquals(403, send(patch("/api/users/{id}", colleague.getId()), as(hr), setRoles(other.getKey())).getStatus());
        assertEquals(204, send(patch("/api/users/{id}", colleague.getId()), as(hr), setRoles(inside.getKey())).getStatus());
        assertEquals(403, send(patch("/api/users/{id}/password", user(wider).getId()), as(hr), "{\"password\":\"Nuova123!\"}").getStatus());
    }

    @Test
    void nobodyGrantsAPermissionTheyDoNotHave() throws Exception {
        Role mine = role(rw("user", PermScope.ALL), rw("contact", PermScope.OWN));
        User hr = user(mine);
        Role target = role();
        String item = "{\"permissions\":[{\"resource\":\"%s\",\"canRead\":true,\"canWrite\":true,\"canExecute\":%s,\"scope\":\"%s\"}]}";

        for (Role role : List.of(target, mine)) {
            assertEquals(403, send(put("/api/roles/{id}/permissions", role.getId()), as(hr), item.formatted("contact", false, "ALL")).getStatus());
            assertEquals(403, send(put("/api/roles/{id}/permissions", role.getId()), as(hr), item.formatted("contact", true, "OWN")).getStatus());
            assertEquals(403, send(put("/api/roles/{id}/permissions", role.getId()), as(hr), item.formatted("workflow", false, "OWN")).getStatus());
        }
        Permission unchanged = permissions.findByRole_IdAndResource(mine.getId(), "contact").orElseThrow();
        assertEquals(PermScope.OWN, unchanged.getScope());
        assertEquals(200, send(put("/api/roles/{id}/permissions", target.getId()), as(hr), item.formatted("contact", false, "OWN")).getStatus());
        // e un ruolo più largo del suo non lo può nemmeno restringere o eliminare
        Role wider = role(ro("contact", PermScope.ALL));
        assertEquals(403, send(put("/api/roles/{id}/permissions", wider.getId()), as(hr), "{\"permissions\":[]}").getStatus());
        assertEquals(403, send(delete("/api/roles/{id}", wider.getId()), as(hr), "").getStatus());
        assertEquals(403, send(put("/api/roles/{id}/permissions", systemRole("admin").getId()), as(user(systemRole("manager"))), "{\"permissions\":[]}").getStatus());
    }

    @Test
    void anApiKeyManagesNeitherUsersNorRolesNorKeys() throws Exception {
        String key = apiKey(systemRole("owner"));
        User someone = user(systemRole("viewer"));
        Role role = role();
        UUID otherKey = apiKeys.findAll().getFirst().getId();

        assertEquals(403, invite(withKey(key), "viewer"));
        assertEquals(403, send(patch("/api/users/{id}", someone.getId()), withKey(key), setRoles("owner")).getStatus());
        assertEquals(403, send(patch("/api/users/{id}/password", someone.getId()), withKey(key), "{\"password\":\"Nuova123!\"}").getStatus());
        assertEquals(403, send(delete("/api/users/{id}", someone.getId()), withKey(key), "").getStatus());
        assertEquals(403, send(post("/api/roles"), withKey(key), "{\"key\":\"x%s\",\"label\":\"X\"}".formatted(System.nanoTime())).getStatus());
        assertEquals(403, send(put("/api/roles/{id}/permissions", role.getId()), withKey(key), "{\"permissions\":[]}").getStatus());
        assertEquals(403, send(delete("/api/roles/{id}", role.getId()), withKey(key), "").getStatus());
        assertEquals(403, send(post("/api/api-keys"), withKey(key), "{\"name\":\"figlia\",\"roleKey\":\"viewer\"}").getStatus());
        assertEquals(403, send(delete("/api/api-keys/{id}", otherKey), withKey(key), "").getStatus());
        // leggere resta possibile: lo decide il permesso sul ruolo
        assertEquals(200, mvc.perform(get("/api/users").with(withKey(key))).andReturn().getResponse().getStatus());
    }

    @Test
    void aKeyCannotCarryMoreThanItsCreator() throws Exception {
        User manager = user(systemRole("manager"));
        String body = "{\"name\":\"integrazione\",\"roleKey\":\"%s\"}";
        assertEquals(403, send(post("/api/api-keys"), as(manager), body.formatted("owner")).getStatus());
        assertEquals(403, send(post("/api/api-keys"), as(manager), body.formatted("admin")).getStatus());
        assertEquals(200, send(post("/api/api-keys"), as(manager), body.formatted("agent")).getStatus());
    }

    private void onlyActiveOwners(User... keep) {
        List<UUID> ids = java.util.Arrays.stream(keep).map(User::getId).toList();
        for (User u : users.findAll()) {
            if (!ids.contains(u.getId()) && rolesOf(u).contains("owner")) jdbc.update("update users set is_active = false where id = ?", u.getId());
        }
    }

    @Test
    void theLastActiveOwnerStays() throws Exception {
        User owner = user(systemRole("owner"));
        onlyActiveOwners(owner);

        assertEquals(400, send(patch("/api/users/{id}", owner.getId()), as(owner), setRoles("admin")).getStatus());
        assertEquals(400, send(patch("/api/users/{id}", owner.getId()), as(owner), "{\"roleKeys\":[]}").getStatus());
        assertEquals(400, send(patch("/api/users/{id}", owner.getId()), as(owner), "{\"isActive\":false}").getStatus());
        assertEquals(400, send(delete("/api/users/{id}", owner.getId()), as(owner), "").getStatus());
        // cambiarsi nome sì, e con un secondo owner si può lasciare il ruolo
        assertEquals(204, send(patch("/api/users/{id}", owner.getId()), as(owner), "{\"name\":\"Capo\"}").getStatus());
        user(systemRole("owner"));
        assertEquals(204, send(patch("/api/users/{id}", owner.getId()), as(owner), setRoles("admin")).getStatus());
    }

    // due owner che si tolgono a vicenda nello stesso istante: uno dei due deve restare
    @Test
    void twoOwnersCannotRemoveEachOther() throws Exception {
        for (int round = 0; round < 5; round++) {
            User a = user(systemRole("owner"));
            User b = user(systemRole("owner"));
            onlyActiveOwners(a, b);
            Actor actorA = actor(a);
            Actor actorB = actor(b);
            CyclicBarrier start = new CyclicBarrier(2);
            int removed = 0;
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Callable<Boolean> aRemovesB = () -> tryDeactivate(start, actorA, b);
                Callable<Boolean> bRemovesA = () -> tryDeactivate(start, actorB, a);
                for (Future<Boolean> f : List.of(pool.submit(aRemovesB), pool.submit(bRemovesA))) if (f.get()) removed++;
            }
            assertEquals(1, removed);
        }
    }

    private boolean tryDeactivate(CyclicBarrier start, Actor who, User target) throws Exception {
        start.await();
        try {
            userService.deactivate(who, target.getId());
            return true;
        } catch (it.northleap.backend.exceptions.BadRequestException e) {
            return false;
        }
    }

    @Test
    void rolesAlreadyAssignedCanBeSentAgain() throws Exception {
        User owner = user(systemRole("owner"));
        User agent = user(systemRole("agent"));
        assertEquals(204, send(patch("/api/users/{id}", agent.getId()), as(owner), setRoles("agent")).getStatus());
        assertEquals(204, send(patch("/api/users/{id}", agent.getId()), as(owner), setRoles("agent", "viewer", "viewer")).getStatus());
        assertEquals(Set.of("agent", "viewer"), rolesOf(agent));
    }

    @Test
    void invitesDoNotDuplicateAnAccount() throws Exception {
        User owner = user(systemRole("owner"));
        User existing = user(systemRole("viewer"));
        assertEquals("EMAIL_TAKEN", JsonPath.read(send(post("/api/users/invite"), as(owner),
                "{\"email\":\"%s\",\"roleKey\":\"viewer\"}".formatted(existing.getEmail().toUpperCase())).getContentAsString(), "$.code"));

        // due inviti alla stessa persona: il secondo che viene usato trova l'account già creato
        String email = newEmail();
        String accept = "{\"token\":\"%s\",\"name\":\"Ada\",\"password\":\"Nuova123!\"}";
        String first = JsonPath.read(send(post("/api/users/invite"), as(owner), "{\"email\":\"%s\",\"roleKey\":\"viewer\"}".formatted(email)).getContentAsString(), "$.inviteToken");
        String second = JsonPath.read(send(post("/api/users/invite"), as(owner), "{\"email\":\"%s\",\"roleKey\":\"viewer\"}".formatted(email)).getContentAsString(), "$.inviteToken");
        assertEquals(200, send(post("/api/users/accept-invite"), anonymous(), accept.formatted(first)).getStatus());
        MockHttpServletResponse again = send(post("/api/users/accept-invite"), anonymous(), accept.formatted(second));
        assertEquals(400, again.getStatus());
        assertEquals("EMAIL_TAKEN", JsonPath.read(again.getContentAsString(), "$.code"));
    }

    // prima i permessi di un tipo nuovo arrivavano al riavvio, e nemmeno l'owner poteva usarlo o darlo ad altri
    @Test
    void aNewObjectTypeIsUsableRightAway() throws Exception {
        String key = "t" + System.nanoTime();
        User owner = user(systemRole("owner"));
        assertEquals(200, send(post("/api/objects"), as(owner), """
                {"key":"%s","label":"Prova","pluralLabel":"Prove","fields":[{"key":"name","label":"Nome","type":"TEXT"}]}""".formatted(key)).getStatus());
        assertEquals(200, mvc.perform(get("/api/records/{key}", key).with(as(owner))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/api/records/{key}", key).with(as(user(role(ro("contact", PermScope.ALL))))))
                .andReturn().getResponse().getStatus());
    }
}
