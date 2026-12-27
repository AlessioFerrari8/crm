package it.northleap.backend.services.today;

import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.PermAction;
import it.northleap.backend.services.RbacService;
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

    // owner: a chi limitare le righe, null = nessun limite
    public record Scoped(UUID typeId, String key, UUID owner) {

        // `owner` come nome del parametro deve essere unico nella query: lo dà chi chiama
        String condition(String alias, String param) {
            return owner == null ? "TRUE" : alias + ".owner_id = :" + param;
        }

        boolean covers(UUID ownerId) {
            return owner == null || owner.equals(ownerId);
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
        if (!resolution.allowed()) {
            return Optional.empty();
        }
        return objectTypeRepository.findByKey(key)
                .filter(ObjectType::isEnabled)
                .map(type -> new Scoped(type.getId(), key, resolution.scope() == PermScope.OWN ? actor.id() : null));
    }
}
