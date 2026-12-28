package app.crm.services.today;

import app.crm.entities.Role;
import app.crm.entities.User;
import app.crm.entities.Workspace;
import app.crm.exceptions.NotFoundException;
import app.crm.exceptions.RbacDeniedException;
import app.crm.repositories.RoleRepository;
import app.crm.repositories.UserRepository;
import app.crm.repositories.WorkspaceRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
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
    private final WorkspaceRepository workspaceRepository;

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
        Set<String> roles = setupRoles(actor);
        if (roles.isEmpty()) {
            return null;
        }
        List<String> hidden = workspaceRepository.findTopByOrderByCreatedAtAsc().map(Workspace::getHiddenSteps)
                .orElse(List.of());
        List<TodayResponse.Step> list = steps.stream()
                .filter(step -> !step.ownerOnly() || roles.contains("owner"))
                .filter(step -> !hidden.contains(step.key()))
                .filter(FirstStep::needed)
                .sorted(Comparator.comparingInt(FirstStep::order))
                .map(step -> new TodayResponse.Step(step.key(), step.done(), step.route()))
                .toList();
        return list.stream().allMatch(TodayResponse.Step::done) ? null : list;
    }

    @Transactional
    public void hideStep(Actor actor, String key) {
        if (setupRoles(actor).isEmpty()) {
            throw new RbacDeniedException();
        }
        Workspace workspace = workspaceRepository.findForUpdate()
                .filter(w -> steps.stream().anyMatch(step -> step.key().equals(key)))
                .orElseThrow(() -> new NotFoundException("Passo non trovato"));
        Set<String> hidden = new TreeSet<>(Optional.ofNullable(workspace.getHiddenSteps()).orElse(List.of()));
        hidden.add(key);
        workspace.setHiddenSteps(List.copyOf(hidden));
    }

    private Set<String> setupRoles(Actor actor) {
        if (actor.type() != ActorType.USER) {
            return Set.of();
        }
        return roleRepository.findAllById(actor.roleIds()).stream().map(Role::getKey)
                .filter(SETUP_ROLES::contains).collect(Collectors.toSet());
    }
}
