package app.crm.services;

import app.crm.entities.PermScope;
import app.crm.entities.Permission;
import app.crm.entities.Role;
import app.crm.repositories.PermissionRepository;
import app.crm.repositories.RoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

// i permessi di partenza di ogni ruolo su una risorsa. Li usano i seeder all'avvio e ObjectsService quando nasce un tipo:
// prima arrivavano al riavvio successivo, e fino ad allora il tipo nuovo non lo poteva usare nemmeno l'owner
@Service
@RequiredArgsConstructor
public class PermissionDefaultsService {

    // RECORDS: un tipo di record. ADMIN: solo owner e admin. MONEY: anche il manager, niente ad agente e viewer
    public enum Profile { RECORDS, ADMIN, MONEY }

    public static final List<String> FIXED_RESOURCES = List.of("page", "chart", "workflow", "user", "apikey", "time", "campaign");

    // tabelle di servizio seminate senza proprietario: con scope OWN non le vedrebbe nessuno
    private static final Set<String> SHARED_LOOKUPS = Set.of("vat_rate", "payment_method");

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;

    // il catalogo è dell'azienda, non di chi lo ha caricato: anche "member" lavora su quello di tutti
    private static final Set<String> SHARED_CATALOGUE = Set.of("product", "price_book", "price_book_item");

    // solo le righe che mancano: un permesso che c'è già, anche tolto dall'utente, non si tocca
    public void ensure(String resource, Profile profile) {
        List<Permission> missing = roleRepository.findAll().stream()
                .filter(role -> permissionRepository.findByRole_IdAndResource(role.getId(), resource).isEmpty())
                .map(role -> build(role, resource, profile))
                .toList();
        permissionRepository.saveAll(missing);
    }

    // vari permessi, in base al ruolo assegnato
    public static Permission build(Role role, String resource, Profile profile) {
        Permission permission = new Permission();
        permission.setRole(role);
        permission.setResource(resource);
        permission.setScope(PermScope.ALL);

        // le risorse fisse di sempre hanno regole loro, qui sotto: il profilo vale per le altre
        if (profile != Profile.RECORDS && !FIXED_RESOURCES.contains(resource)) {
            boolean allowed = Set.of("owner", "admin").contains(role.getKey())
                    || profile == Profile.MONEY && "manager".equals(role.getKey());
            permission.setCanRead(allowed);
            permission.setCanWrite(allowed);
            permission.setCanExecute(allowed);
            return permission;
        }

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
                    if (!SHARED_CATALOGUE.contains(resource)) permission.setScope(PermScope.OWN);
                }
            }
            default -> {
                // ruoli custom futuri: nessun permesso di default
            }
        }

        return permission;
    }
}
