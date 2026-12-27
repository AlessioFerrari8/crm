package it.northleap.backend.services;

import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Permission;
import it.northleap.backend.entities.Role;
import it.northleap.backend.entities.User;
import it.northleap.backend.entities.UserRole;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.exceptions.RbacDeniedException;
import it.northleap.backend.repositories.PermissionRepository;
import it.northleap.backend.repositories.RoleRepository;
import it.northleap.backend.repositories.UserRoleRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

// La gerarchia fra ruoli. RbacService dice cosa un ruolo può fare, qui si dice chi può dare, cambiare o togliere quale
// ruolo. Senza, il permesso "user: scrittura" bastava per nominarsi owner
@Service
@RequiredArgsConstructor
public class RoleGuard {

    private static final String OWNER = "owner";
    // owner e admin possono anche cose che la matrice dei permessi non dice (isAdmin), quindi sono due gradini. Tutti gli
    // altri ruoli, compresi quelli creati a mano, si giudicano dai permessi che hanno davvero
    private static final Map<String, Integer> LEVELS = Map.of(OWNER, 2, "admin", 1);

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRoleRepository userRoleRepository;

    public boolean isAdmin(Actor actor) {
        return level(actor) > 0;
    }

    // una chiave API finita in mani sbagliate non deve potersi creare un utente o un'altra chiave
    public void assertPerson(Actor actor) {
        if (actor == null || actor.type() != ActorType.USER) {
            throw new RbacDeniedException("Utenti, ruoli e chiavi si gestiscono da un account, non con una API key");
        }
    }

    // un ruolo lo tocca solo chi può almeno altrettanto
    public void assertCanManage(Actor actor, Role role) {
        if (level(role) > level(actor)) {
            throw new RbacDeniedException("Il ruolo " + role.getLabel() + " è superiore al tuo");
        }
        assertHolds(actor, permissionRepository.findByRole_Id(role.getId()));
    }

    // e un utente solo chi potrebbe assegnargli tutti i ruoli che ha
    public void assertCanManage(Actor actor, User user) {
        userRoleRepository.findByUser_Id(user.getId()).forEach(ur -> assertCanManage(actor, ur.getRole()));
    }

    // nessuno dà ad altri un permesso che non ha, né uno scope più largo del suo. L'owner può tutto per definizione
    public void assertHolds(Actor actor, Collection<Permission> wanted) {
        if (level(actor) == LEVELS.get(OWNER)) return;
        Map<String, List<Permission>> mine = permissionRepository.findByRole_IdIn(actor.roleIds()).stream()
                .collect(Collectors.groupingBy(Permission::getResource));
        for (Permission p : wanted) {
            List<Permission> held = mine.getOrDefault(p.getResource(), List.of());
            if (!covers(held, p, Permission::isCanRead) || !covers(held, p, Permission::isCanWrite)
                    || !covers(held, p, Permission::isCanExecute)) {
                throw new RbacDeniedException("Non puoi dare permessi che non hai: " + p.getResource());
            }
        }
    }

    // TEAM vale come ALL, vedi RecordAccessService
    private static boolean covers(List<Permission> held, Permission wanted, Predicate<Permission> action) {
        return !action.test(wanted) || held.stream().anyMatch(h -> action.test(h)
                && (h.getScope() != PermScope.OWN || wanted.getScope() == PermScope.OWN));
    }

    // senza un owner attivo nessuno può più nominarne uno: si rimedia solo a mano sul database. Il lock sul ruolo mette in
    // fila due owner che si tolgono a vicenda nello stesso istante. Da chiamare prima di togliere il ruolo o disattivare
    public void assertNotLastOwner(User user) {
        Role owner = roleRepository.findForUpdate(OWNER).orElseThrow(() -> new IllegalStateException("Role 'owner' not seeded"));
        boolean isOwner = userRoleRepository.findByUser_Id(user.getId()).stream().map(UserRole::getRole).anyMatch(owner::equals);
        if (user.isActive() && isOwner && userRoleRepository.countOtherActiveUsers(owner.getId(), user.getId()) == 0) {
            throw new BadRequestException("Deve restare almeno un owner attivo");
        }
    }

    private int level(Actor actor) {
        return roleRepository.findAllById(actor.roleIds()).stream().mapToInt(RoleGuard::level).max().orElse(0);
    }

    private static int level(Role role) {
        return LEVELS.getOrDefault(role.getKey(), 0);
    }
}
