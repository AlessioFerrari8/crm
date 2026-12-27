package it.northleap.backend.config;

import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Permission;
import it.northleap.backend.entities.Role;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.repositories.PermissionRepository;
import it.northleap.backend.repositories.RoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/*
* automazione della sicurezza
* ogni volta che viene aggiunto un nuovo object type il sistema
* deve sapere i vari ruoli
*/


@Slf4j
@Component
@RequiredArgsConstructor
@Order(3)
public class PermissionSeeder implements ApplicationRunner {

    private static final List<String> FIXED_RESOURCES = List.of("page", "chart", "workflow", "user", "apikey", "time", "campaign");

    // tabelle di servizio seminate senza proprietario: con scope OWN non le vedrebbe nessuno
    private static final Set<String> SHARED_LOOKUPS = Set.of("vat_rate", "payment_method");
    // inject
    private final RoleRepository roleRepository;
    private final ObjectTypeRepository objectTypeRepository;
    private final PermissionRepository permissionRepository;

    @Override
    public void run(ApplicationArguments args) {
        List<String> objectTypeKeys = objectTypeRepository.findAll().stream().map(ObjectType::getKey).toList();
        List<String> resources = Stream.concat(FIXED_RESOURCES.stream(), objectTypeKeys.stream()).distinct().toList();

        tightenMember();
        resources.forEach(this::seed);
    }

    // "member" nasceva con lettura e scrittura sui record di TUTTI, ed è il ruolo di chi si registra da solo. Sui database
    // di allora si corregge una volta, e solo se la matrice è ancora quella di partenza: una riga diversa vuol dire che
    // qualcuno ha scelto. defaultsVersion segna che è già stato deciso, così chi dopo rimette ALL se lo tiene
    private void tightenMember() {
        Role member = roleRepository.findByKey("member").orElse(null);
        if (member == null || member.getDefaultsVersion() != null) return;

        List<Permission> rows = permissionRepository.findByRole_Id(member.getId());
        if (rows.stream().allMatch(row -> isFirstDefault(member, row))) {
            for (Permission row : rows) {
                Permission now = buildPermission(member, row.getResource());
                row.setCanRead(now.isCanRead());
                row.setCanWrite(now.isCanWrite());
                row.setCanExecute(now.isCanExecute());
                row.setScope(now.getScope());
            }
            permissionRepository.saveAll(rows);
        } else {
            log.warn("I permessi del ruolo member sono stati personalizzati e restano com'erano: chi si registra da solo può "
                    + "vedere record di altri dove lo scope è ALL");
        }
        member.setDefaultsVersion(1);
        roleRepository.save(member);
    }

    // i permessi che "member" riceveva all'inizio. Sulle risorse fisse non sono mai cambiati
    private static boolean isFirstDefault(Role member, Permission row) {
        if (FIXED_RESOURCES.contains(row.getResource())) {
            Permission same = buildPermission(member, row.getResource());
            return row.isCanRead() == same.isCanRead() && row.isCanWrite() == same.isCanWrite()
                    && row.isCanExecute() == same.isCanExecute() && row.getScope() == same.getScope();
        }
        return row.isCanRead() && row.isCanWrite() && !row.isCanExecute() && row.getScope() == PermScope.ALL;
    }

    // solo le righe che mancano. Chiamato anche quando nasce un tipo nuovo (ObjectsService.create): prima i suoi permessi
    // arrivavano al riavvio successivo, e fino ad allora non lo poteva usare nemmeno l'owner
    public void seed(String resource) {
        List<Permission> missing = roleRepository.findAll().stream()
                .filter(role -> permissionRepository.findByRole_IdAndResource(role.getId(), resource).isEmpty())
                .map(role -> buildPermission(role, resource))
                .toList();
        permissionRepository.saveAll(missing);
    }

    // vari permessi, in base al ruolo assegnato
    private static Permission buildPermission(Role role, String resource) {
        Permission permission = new Permission();
        permission.setRole(role);
        permission.setResource(resource);
        permission.setScope(PermScope.ALL);

        switch (role.getKey()) {
            case "owner", "admin", "manager" -> {
                permission.setCanRead(true);
                permission.setCanWrite(true);
                permission.setCanExecute(true);
            }
            case "agent" -> {
                permission.setCanRead(true);
                permission.setCanWrite(true);
                // le ore: un agente vede e scrive solo le sue, il manager invece quelle di tutti
                if ("time".equals(resource)) permission.setScope(PermScope.OWN);
                // una campagna manda migliaia di email che non si annullano, e modelli di stampa e pagine sono di tutti:
                // all'agente solo lettura
                if (Set.of("campaign", "page").contains(resource)) permission.setCanWrite(false);
            }
            case "viewer" -> permission.setCanRead(true);
            case "member" -> {
                // l'utente che si registra da solo: lavora sui record, niente amministrazione
                if (SHARED_LOOKUPS.contains(resource)) {
                    permission.setCanRead(true);
                } else if (FIXED_RESOURCES.contains(resource)) {
                    switch (resource) {
                        case "page", "campaign" -> permission.setCanRead(true);
                        case "chart" -> {
                            permission.setCanRead(true);
                            permission.setCanWrite(true);
                        }

                        // le ore: solo le sue, come l'agent
                        case "time" -> {
                            permission.setCanRead(true);
                            permission.setCanWrite(true);
                            permission.setScope(PermScope.OWN);
                        }
                        // workflow, user, apikey: nessun accesso (gestione utenti, automazioni, chiavi)
                        default -> { }
                    }
                } else {
                    // object type (contatti, preventivi, ticket, ...): lettura e scrittura, ma solo sui propri record
                    permission.setCanRead(true);
                    permission.setCanWrite(true);
                    permission.setScope(PermScope.OWN);
                }
            }
            default -> {
                // ruoli custom futuri: nessun permesso di default
            }
        }

        return permission;
    }
}
