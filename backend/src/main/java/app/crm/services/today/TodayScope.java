package app.crm.services.today;

import app.crm.modules.ModuleService;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.security.Actor;
import app.crm.security.PermAction;
import app.crm.services.RbacService;
import app.crm.services.RecordAccessService;
import app.crm.services.ScopeFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

// Il permesso sul tipo e il limite OWN, decisi in un posto solo per tutte le query di questa cartella
@Component
@RequiredArgsConstructor
public class TodayScope {

    private final ObjectTypeRepository objectTypeRepository;
    private final RbacService rbacService;
    private final RecordAccessService recordAccess;
    private final ModuleService moduleService;

    public record Scoped(UUID typeId, String key, ScopeFilter filter) {

        // il valore del parametro di condition, null = nessun limite e nessun parametro
        public UUID owner() {
            return filter.ownerId();
        }

        // `param` deve essere unico nella query: lo dà chi chiama
        public String condition(String alias, String param) {
            return filter.toSql(alias, param);
        }
    }

    // vuoto = il tipo non esiste, è spento o l'attore non lo può leggere
    public Optional<Scoped> read(Actor actor, String key) {
        return scoped(actor, key, PermAction.READ);
    }

    public Optional<Scoped> write(Actor actor, String key) {
        return scoped(actor, key, PermAction.WRITE);
    }

    private Optional<Scoped> scoped(Actor actor, String key, PermAction action) {
        RbacService.Resolution resolution = rbacService.resolve(actor.roleIds(), key, action);
        if (!resolution.allowed() || !moduleService.isTypeEnabled(key)) {
            return Optional.empty();
        }
        return objectTypeRepository.findByKey(key)
                .map(type -> new Scoped(type.getId(), key, recordAccess.scopeFilter(actor, resolution.scope(), key)));
    }
}
