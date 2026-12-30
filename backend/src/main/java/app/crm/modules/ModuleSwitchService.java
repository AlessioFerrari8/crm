package app.crm.modules;

import app.crm.exceptions.ApiException;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.WorkspaceRepository;
import app.crm.security.Actor;
import app.crm.services.AuditService;
import app.crm.services.PermissionDefaultsService;
import app.crm.services.PermissionDefaultsService.Profile;
import app.crm.services.RoleGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// L'elenco dei moduli e i loro interruttori. Spegnere non cancella niente: i record restano, e tornano riaccendendo
@Service
@RequiredArgsConstructor
public class ModuleSwitchService {

    static final Duration UNDO_TIME = Duration.ofMinutes(10);

    // alcuni moduli tengono le loro cose in tabelle proprie: senza contarle, chi manda campagne vedrebbe "Campagne: 0"
    private static final String KEPT = """
            SELECT t.module_key, count(*) AS total FROM record r JOIN object_type t ON t.id = r.object_type_id
            WHERE r.is_deleted = false AND t.module_key IS NOT NULL GROUP BY t.module_key
            UNION ALL SELECT 'marketing', count(*) FROM campaign
            UNION ALL SELECT 'marketing', count(*) FROM nps_survey
            UNION ALL SELECT 'projects', count(*) FROM time_entry
            UNION ALL SELECT 'support', count(*) FROM portal_user
            UNION ALL SELECT 'channel_email', count(*) FROM mailbox_config
            UNION ALL SELECT 'channel_phone', count(*) FROM activity WHERE kind = 'call' AND is_deleted = false
            UNION ALL SELECT 'channel_meetings', count(*) FROM activity WHERE kind = 'meeting' AND is_deleted = false
            UNION ALL SELECT 'channel_whatsapp', count(*) FROM activity WHERE kind = 'chat' AND channel = 'whatsapp' AND is_deleted = false
            UNION ALL SELECT 'agents', count(*) FROM api_key WHERE revoked_at IS NULL
            """;

    private final AppModuleRepository modules;
    private final ObjectTypeRepository objectTypes;
    private final ModuleService moduleService;
    private final WorkspaceRepository workspaces;
    private final PermissionDefaultsService permissionDefaults;
    private final AuditService auditService;
    private final ObjectProvider<ModuleReady> ready;
    private final RoleGuard roleGuard;
    private final JdbcTemplate jdbc;

    // com'erano i moduli toccati dall'ultima modifica. Solo l'ultima: annullarne una più vecchia rovinerebbe le seguenti
    private volatile Undo undo;

    private record Undo(String token, Instant expiresAt, Map<String, Boolean> before, UUID by) {
    }

    public List<ModuleView> list() {
        Map<String, Long> records = new HashMap<>();
        jdbc.query(KEPT, rs -> {
            records.merge(rs.getString("module_key"), rs.getLong("total"), Long::sum);
        });
        Map<String, List<String>> types = typesByModule();
        Set<String> ready = readyKeys();
        return BuiltinModules.ALL.stream()
                .filter(m -> isShown(m, ready))
                .map(m -> new ModuleView(m.key(), moduleService.name(m.key()),
                        moduleService.about(m.key()), m.group(), types.getOrDefault(m.key(), List.of()),
                        m.pages(), m.requires().stream().filter(k -> isShown(BuiltinModules.find(k), ready)).toList(),
                        moduleService.isEnabled(m.key()), m.alwaysOn(), m.onAtStart(), records.getOrDefault(m.key(), 0L)))
                .toList();
    }

    // tutti insieme o nessuno. Accendere un modulo accende quelli che gli servono; spegnerne uno che serve ad altri si
    // rifiuta con i loro nomi, a meno di spegnere anche quelli
    @Transactional
    public ModuleChange set(Actor actor, Map<String, Boolean> wanted, boolean cascade, String ip) {
        oneAtATime();
        Set<String> ready = readyKeys();
        wanted.forEach((key, enabled) -> {
            BuiltinModule module = BuiltinModules.find(key);
            if (module == null || !isShown(module, ready)) {
                throw new ApiException(HttpStatus.NOT_FOUND, "MODULE_NOT_FOUND", Map.of("key", key));
            }
            if (module.alwaysOn() && !enabled) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "MODULE_ALWAYS_ON",
                        Map.of("module", moduleService.name(key)));
            }
        });

        Map<String, Boolean> target = new TreeMap<>(wanted);
        wanted.forEach((key, enabled) -> {
            if (enabled) switchOnRequired(BuiltinModules.find(key), wanted, target);
        });
        wanted.forEach((key, enabled) -> {
            if (enabled) return;
            // uno che non si vede ancora non si tocca: resta com'è, e spento finché gli manca questo
            List<String> dependents = dependents(key, target).stream()
                    .filter(k -> isShown(BuiltinModules.find(k), ready)).toList();
            if (!cascade && !dependents.isEmpty()) throw inUse(key, dependents);
            dependents.forEach(k -> target.put(k, false));
        });
        return write(actor, target, ip, true);
    }

    // la configurazione guidata: i moduli sono già completi di quelli che gli servono, e ci sono anche quelli che
    // compariranno più avanti
    @Transactional
    public ModuleChange apply(Actor actor, Map<String, Boolean> target, String ip) {
        return write(actor, target, ip, true);
    }

    boolean isShown(BuiltinModule module) {
        return isShown(module, readyKeys());
    }

    @Transactional
    public ModuleChange undo(Actor actor, String token, String ip) {
        oneAtATime();
        Undo last = undo;
        if (last == null || !last.token().equals(token) || Instant.now().isAfter(last.expiresAt())) {
            throw new ApiException(HttpStatus.GONE, "MODULE_UNDO_EXPIRED");
        }
        if (!Objects.equals(last.by(), actor.id()) && !roleGuard.isOwner(actor)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "MODULE_UNDO_NOT_YOURS");
        }
        return write(actor, last.before(), ip, false);
    }

    // due modifiche insieme lascerebbero acceso un modulo senza quello che gli serve
    private void oneAtATime() {
        workspaces.findForUpdate();
        moduleService.refresh();
    }

    private void switchOnRequired(BuiltinModule module, Map<String, Boolean> wanted, Map<String, Boolean> target) {
        for (String key : module.requires()) {
            if (Boolean.FALSE.equals(wanted.get(key))) throw inUse(key, List.of(module.key()));
            target.put(key, true);
            switchOnRequired(BuiltinModules.find(key), wanted, target);
        }
    }

    // chi, acceso, ha bisogno di questo, anche passando per un altro
    private Set<String> dependents(String key, Map<String, Boolean> target) {
        Set<String> found = new LinkedHashSet<>();
        for (BuiltinModule module : BuiltinModules.ALL) {
            boolean on = target.getOrDefault(module.key(), moduleService.isEnabled(module.key()));
            if (on && module.requires().contains(key)) {
                found.add(module.key());
                found.addAll(dependents(module.key(), target));
            }
        }
        return found;
    }

    private ApiException inUse(String key, List<String> dependents) {
        return new ApiException(HttpStatus.CONFLICT, "MODULE_IN_USE", Map.of("module", moduleService.name(key),
                "neededBy", dependents.stream().map(moduleService::name).collect(Collectors.joining(", "))));
    }

    private ModuleChange write(Actor actor, Map<String, Boolean> target, String ip, boolean undoable) {
        Map<String, AppModule> rows = modules.findAllById(target.keySet()).stream()
                .collect(Collectors.toMap(AppModule::getKey, Function.identity()));
        Map<String, Boolean> before = new HashMap<>();
        target.forEach((key, enabled) -> {
            AppModule row = rows.computeIfAbsent(key, this::newRow);
            if (row.isEnabled() == enabled) return;
            before.put(key, row.isEnabled());
            row.setEnabled(enabled);
            modules.save(row);
            auditService.log(actor, enabled ? "enable" : "disable", "module", key, null, ip);
        });
        if (before.isEmpty()) return new ModuleChange(list(), null, null);

        Map<String, List<String>> types = typesByModule();
        before.keySet().stream().filter(target::get).flatMap(key -> types.getOrDefault(key, List.of()).stream())
                .forEach(type -> permissionDefaults.ensure(type, Profile.RECORDS));
        moduleService.refresh();

        Undo next = undoable ? new Undo(UUID.randomUUID().toString(), Instant.now().plus(UNDO_TIME), before, actor.id()) : null;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                undo = next;
            }
        });
        return new ModuleChange(list(), next == null ? null : next.token(), next == null ? null : next.expiresAt());
    }

    private AppModule newRow(String key) {
        AppModule row = new AppModule();
        row.setKey(key);
        row.setSource("builtin");
        return row;
    }

    private Map<String, List<String>> typesByModule() {
        return objectTypes.findSwitches().stream().filter(t -> t.moduleKey() != null)
                .collect(Collectors.groupingBy(TypeSwitch::moduleKey, Collectors.mapping(TypeSwitch::key, Collectors.toList())));
    }

    private Set<String> readyKeys() {
        return ready.stream().map(ModuleReady::key).collect(Collectors.toSet());
    }

    private static boolean isShown(BuiltinModule module, Set<String> ready) {
        return !BuiltinModules.BASE.equals(module.key()) && (!module.awaited() || ready.contains(module.key()));
    }
}
