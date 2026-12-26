package it.northleap.backend.services;

import it.northleap.backend.entities.Role;
import it.northleap.backend.repositories.RoleRepository;
import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Set;

// La gerarchia fra ruoli. RbacService dice cosa un ruolo può fare, qui si dice quali ruoli contano come amministratori
@Service
@RequiredArgsConstructor
public class RoleGuard {

    private static final Set<String> ADMINS = Set.of("owner", "admin");

    private final RoleRepository roleRepository;

    public boolean isAdmin(Actor actor) {
        return roleRepository.findAllById(actor.roleIds()).stream().map(Role::getKey).anyMatch(ADMINS::contains);
    }
}
