package it.northleap.backend.authz;

import it.northleap.backend.AbstractIntegrationTest;
import it.northleap.backend.entities.ApiKey;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Permission;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.Role;
import it.northleap.backend.entities.User;
import it.northleap.backend.entities.UserRole;
import it.northleap.backend.entities.UserRoleId;
import it.northleap.backend.portal.PortalAuthenticationFilter;
import it.northleap.backend.repositories.ApiKeyRepository;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.repositories.PermissionRepository;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.repositories.RoleRepository;
import it.northleap.backend.repositories.UserRepository;
import it.northleap.backend.repositories.UserRoleRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import it.northleap.backend.security.JwtService;
import it.northleap.backend.security.UserPrincipal;
import it.northleap.backend.services.HashUtil;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

/**
 * Base dei test di autorizzazione: utenti, ruoli, chiavi e record creati al volo, e richieste HTTP che
 * attraversano la catena di sicurezza vera. Il database e' condiviso fra le classi, quindi ogni test crea i
 * propri dati con nomi casuali e non conta mai "tutti i record".
 */
public abstract class AbstractAuthzTest extends AbstractIntegrationTest {

    protected static final String PASSWORD = "Abcdef1!";
    private static final AtomicInteger IP = new AtomicInteger();

    @Autowired private WebApplicationContext context;
    @Autowired private PortalAuthenticationFilter portalAuthenticationFilter;
    @Autowired protected UserRepository users;
    @Autowired protected RoleRepository roles;
    @Autowired protected UserRoleRepository userRoles;
    @Autowired protected PermissionRepository permissions;
    @Autowired protected ObjectTypeRepository objectTypes;
    @Autowired protected RecordRepository records;
    @Autowired protected ApiKeyRepository apiKeys;
    @Autowired protected PasswordEncoder passwordEncoder;
    @Autowired protected JwtService jwtService;

    protected MockMvc mvc;

    @BeforeEach
    void buildMockMvc() {
        // il filtro del portale sta fuori dalla catena di Spring Security: nel server lo registra Spring Boot, qui no
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(portalAuthenticationFilter).apply(springSecurity()).build();
    }

    protected record Perm(String resource, boolean read, boolean write, boolean execute, PermScope scope) { }

    protected static Perm rw(String resource, PermScope scope) {
        return new Perm(resource, true, true, false, scope);
    }

    protected static Perm ro(String resource, PermScope scope) {
        return new Perm(resource, true, false, false, scope);
    }

    /** Ruolo custom con esattamente questi permessi. */
    protected Role role(Perm... perms) {
        Role role = new Role();
        role.setKey("r_" + UUID.randomUUID().toString().replace("-", ""));
        role.setLabel("Ruolo di prova");
        role = roles.save(role);
        for (Perm p : perms) {
            Permission row = new Permission();
            row.setRole(role);
            row.setResource(p.resource());
            row.setCanRead(p.read());
            row.setCanWrite(p.write());
            row.setCanExecute(p.execute());
            row.setScope(p.scope());
            permissions.save(row);
        }
        return role;
    }

    protected Role systemRole(String key) {
        return roles.findByKey(key).orElseThrow();
    }

    protected User user(Role... roleList) {
        User user = new User();
        user.setEmail("u" + UUID.randomUUID().toString().replace("-", "") + "@test.com");
        user.setName("Utente di prova");
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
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

    /** Chiave API in chiaro, da mandare nell'header X-Api-Key. */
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

    protected Record record(String type, User owner, Object... keysAndValues) {
        ObjectType objectType = objectTypes.findByKey(type).orElseThrow();
        Map<String, Object> data = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            data.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        Record record = new Record();
        record.setObjectType(objectType);
        record.setTitle(String.valueOf(data.getOrDefault("name", data.getOrDefault("subject", type + " di prova"))));
        record.setStatus(data.get("status") == null ? null : data.get("status").toString());
        record.setOwnerId(owner == null ? null : owner.getId());
        record.setData(data);
        return records.save(record);
    }

    protected Record reload(Record record) {
        return records.findById(record.getId()).orElseThrow();
    }

    /** Come il browser: cookie di accesso valido e token CSRF. */
    protected RequestPostProcessor as(User user) {
        String token = jwtService.generateAccessToken(new UserPrincipal(users.findById(user.getId()).orElseThrow()));
        return request -> {
            request.addHeader("Authorization", "Bearer " + token);
            return fresh(csrf().postProcessRequest(request));
        };
    }

    protected RequestPostProcessor withKey(String rawKey) {
        return request -> {
            request.addHeader("X-Api-Key", rawKey);
            return fresh(request);
        };
    }

    protected RequestPostProcessor anonymous() {
        return request -> fresh(csrf().postProcessRequest(request));
    }

    // un indirizzo diverso a ogni richiesta: il limite per IP non deve decidere l'esito di questi test
    private static org.springframework.mock.web.MockHttpServletRequest fresh(
            org.springframework.mock.web.MockHttpServletRequest request) {
        int n = IP.incrementAndGet();
        request.setRemoteAddr("10." + (n >> 16 & 255) + "." + (n >> 8 & 255) + "." + (n & 255));
        return request;
    }

    protected static List<String> list(String... values) {
        return Arrays.asList(values);
    }
}
