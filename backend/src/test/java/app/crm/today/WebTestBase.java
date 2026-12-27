package app.crm.today;

import app.crm.AbstractIntegrationTest;
import app.crm.entities.ApiKey;
import app.crm.entities.ObjectType;
import app.crm.entities.PermScope;
import app.crm.entities.Permission;
import app.crm.entities.Record;
import app.crm.entities.Role;
import app.crm.entities.User;
import app.crm.entities.UserRole;
import app.crm.entities.UserRoleId;
import app.crm.repositories.ApiKeyRepository;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.PermissionRepository;
import app.crm.repositories.RecordRepository;
import app.crm.repositories.RoleRepository;
import app.crm.repositories.UserRepository;
import app.crm.repositories.UserRoleRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import app.crm.security.JwtService;
import app.crm.security.UserPrincipal;
import app.crm.services.HashUtil;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

// Utenti, ruoli, chiavi e record creati al volo, e richieste che attraversano la catena di sicurezza vera. Il database
// è condiviso fra le classi: ogni test crea i suoi dati e non conta mai "tutti i record"
public abstract class WebTestBase extends AbstractIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired protected UserRepository users;
    @Autowired protected RoleRepository roles;
    @Autowired protected UserRoleRepository userRoles;
    @Autowired protected PermissionRepository permissions;
    @Autowired protected ObjectTypeRepository objectTypes;
    @Autowired protected RecordRepository records;
    @Autowired protected ApiKeyRepository apiKeys;
    @Autowired protected JwtService jwtService;

    protected MockMvc mvc;

    @BeforeEach
    void buildMockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    protected record Perm(String resource, boolean write, PermScope scope) { }

    protected static Perm rw(String resource, PermScope scope) {
        return new Perm(resource, true, scope);
    }

    protected static Perm ro(String resource, PermScope scope) {
        return new Perm(resource, false, scope);
    }

    protected Role role(Perm... perms) {
        Role role = new Role();
        role.setKey("t_" + UUID.randomUUID().toString().replace("-", ""));
        role.setLabel("Ruolo di prova");
        role = roles.save(role);
        for (Perm p : perms) {
            Permission row = new Permission();
            row.setRole(role);
            row.setResource(p.resource());
            row.setCanRead(true);
            row.setCanWrite(p.write());
            row.setScope(p.scope());
            permissions.save(row);
        }
        return role;
    }

    protected Role systemRole(String key) {
        return roles.findByKey(key).orElseThrow();
    }

    protected User user(String name, Role... roleList) {
        User user = new User();
        user.setEmail("t" + UUID.randomUUID().toString().replace("-", "") + "@test.com");
        user.setName(name);
        user.setPasswordHash("non-usata");
        user = users.save(user);
        for (Role role : roleList) {
            UserRole link = new UserRole();
            link.setId(new UserRoleId(user.getId(), role.getId()));
            link.setUser(user);
            link.setRole(role);
            userRoles.save(link);
        }
        return user;
    }

    protected Actor actor(User user) {
        return new Actor(user.getId(), ActorType.USER, user.getEmail(),
                userRoles.findByUser_Id(user.getId()).stream().map(ur -> ur.getId().getRoleId()).toList());
    }

    protected String apiKey(Role role) {
        String raw = "nl_" + UUID.randomUUID().toString().replace("-", "");
        ApiKey key = new ApiKey();
        key.setName("chiave di prova");
        key.setKeyHash(HashUtil.sha256Hex(raw));
        key.setPrefix(raw.substring(0, 10));
        key.setRole(role);
        apiKeys.save(key);
        return raw;
    }

    // titolo e stato come li ricaverebbe RecordsService
    protected Record record(String type, User owner, Object... keysAndValues) {
        ObjectType objectType = objectTypes.findByKey(type).orElseThrow();
        Map<String, Object> data = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            data.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        Record record = new Record();
        record.setObjectType(objectType);
        record.setTitle(String.valueOf(data.getOrDefault("title", data.getOrDefault("subject",
                data.getOrDefault("name", data.getOrDefault("number", type))))));
        Object status = data.getOrDefault("status", data.get("stage"));
        record.setStatus(status == null ? null : status.toString());
        record.setOwnerId(owner == null ? null : owner.getId());
        record.setData(data);
        return records.save(record);
    }

    // come il browser: token di accesso valido e CSRF
    protected RequestPostProcessor as(User user) {
        String token = jwtService.generateAccessToken(new UserPrincipal(users.findById(user.getId()).orElseThrow()));
        return request -> {
            request.addHeader("Authorization", "Bearer " + token);
            return csrf().postProcessRequest(request);
        };
    }

    protected RequestPostProcessor withKey(String rawKey) {
        return request -> {
            request.addHeader("X-Api-Key", rawKey);
            return request;
        };
    }
}
