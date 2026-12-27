package it.northleap.backend.services.today;

import it.northleap.backend.entities.Role;
import it.northleap.backend.entities.User;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.repositories.RoleRepository;
import it.northleap.backend.repositories.UserRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class TodayService {

    // i soli che vedono "Primi passi": sono quelli che configurano il programma
    private static final Set<String> SETUP_ROLES = Set.of("owner", "admin");

    private final List<TodaySource> sources;
    private final List<FirstStep> steps;
    private final TodayMoneyService moneyService;
    private final TodayScope scope;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    @Value("${app.timezone:Europe/Rome}")
    private String timezone;

    // i giorni si contano nel fuso dell'azienda, non in UTC
    public ZonedDateTime now() {
        return ZonedDateTime.now(ZoneId.of(timezone));
    }

    public TodayResponse today(Actor actor, ZonedDateTime now) {
        List<TodayBlock> blocks = sources.stream()
                .sorted(Comparator.comparingInt(TodaySource::order))
                .map(source -> source.load(actor, now))
                .flatMap(Optional::stream)
                .toList();
        List<String> canCreate = Stream.of("task", "contact", "quote")
                .filter(key -> scope.write(actor, key).isPresent())
                .toList();
        return new TodayResponse(now.toLocalDate(), firstName(actor), blocks,
                moneyService.money(actor, now).orElse(null), firstSteps(actor), canCreate);
    }

    // l'elenco intero di un blocco o di una riga dei soldi; vuoto anche quando non c'è il permesso
    public TodayBlock list(String key, Actor actor, ZonedDateTime now) {
        Optional<TodayBlock> block = TodayMoneyService.isList(key)
                ? moneyService.list(key, actor, now)
                : sources.stream()
                        .filter(source -> source.key().equals(key))
                        .findFirst()
                        .orElseThrow(() -> new NotFoundException("Elenco non trovato"))
                        .loadAll(actor, now);
        return block.orElseGet(() -> new TodayBlock(key, 0, List.of()));
    }

    private String firstName(Actor actor) {
        if (actor.type() != ActorType.USER) {
            return null;
        }
        return userRepository.findById(actor.id())
                .map(User::getName)
                .map(name -> name.strip().split("\\s+")[0])
                .filter(name -> !name.isEmpty())
                .orElse(null);
    }

    // null quando non c'è niente da mostrare: non è un amministratore o ha finito
    private List<TodayResponse.Step> firstSteps(Actor actor) {
        boolean setsUp = actor.type() == ActorType.USER && roleRepository.findAllById(actor.roleIds()).stream()
                .map(Role::getKey)
                .anyMatch(SETUP_ROLES::contains);
        if (!setsUp) {
            return null;
        }
        List<TodayResponse.Step> list = steps.stream()
                .sorted(Comparator.comparingInt(FirstStep::order))
                .map(step -> new TodayResponse.Step(step.key(), step.done(), step.route()))
                .toList();
        return list.stream().allMatch(TodayResponse.Step::done) ? null : list;
    }
}
