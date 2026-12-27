package it.northleap.backend.controllers;

import it.northleap.backend.dtos.UserOption;
import it.northleap.backend.entities.User;
import it.northleap.backend.exceptions.RbacDeniedException;
import it.northleap.backend.repositories.UserRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import it.northleap.backend.security.CurrentActor;
import it.northleap.backend.security.PermAction;
import it.northleap.backend.services.RbacService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

// I nomi dei colleghi per i selettori di persona. Serve a chiunque lavori sui record, anche senza il permesso "user":
// per questo niente @RequirePerm e niente email né ruoli nella risposta. Una API key invece non è un collega: le serve
// la stessa lettura su "user" della lista completa
@RestController
@RequestMapping("/api/users/options")
@RequiredArgsConstructor
public class UserOptionsController {

    private final UserRepository userRepository;
    private final RbacService rbacService;

    @GetMapping
    public List<UserOption> options(@CurrentActor Actor actor, @RequestParam(defaultValue = "false") boolean includeInactive) {
        if (actor.type() != ActorType.USER && !rbacService.resolve(actor.roleIds(), "user", PermAction.READ).allowed()) {
            throw new RbacDeniedException();
        }
        return userRepository.findAll(Sort.by(Sort.Order.asc("name").ignoreCase())).stream()
                // chi non lavora più qui non si può scegliere, ma il suo nome serve a leggere quello che ha fatto
                .filter(u -> includeInactive || u.isActive())
                .map(u -> new UserOption(u.getId(), Objects.toString(u.getName(), ""), u.isActive()))
                .toList();
    }
}
