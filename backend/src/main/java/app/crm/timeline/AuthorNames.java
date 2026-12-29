package app.crm.timeline;

import app.crm.repositories.UserRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// il nome da scrivere accanto a una nota o a un'attività: quello dell'utente, altrimenti l'email o l'etichetta della chiave API
@Component
@RequiredArgsConstructor
public class AuthorNames {

    private final UserRepository userRepository;

    public String of(Actor actor) {
        if (actor.type() == ActorType.USER) {
            return userRepository.findById(actor.id())
                    .map(u -> u.getName() != null && !u.getName().isBlank() ? u.getName() : u.getEmail())
                    .orElse(actor.email() != null ? actor.email() : "Utente");
        }
        return actor.email() != null ? actor.email() : "API key";
    }
}
