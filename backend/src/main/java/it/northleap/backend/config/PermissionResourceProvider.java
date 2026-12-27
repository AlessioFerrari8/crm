package it.northleap.backend.config;

import it.northleap.backend.services.PermissionDefaultsService.Profile;

import java.util.Map;

// una risorsa di permesso che non è un tipo di record (per esempio la contabilità): la funzione che ne ha bisogno
// registra un bean, e all'avvio ogni ruolo riceve i permessi del profilo scelto
public interface PermissionResourceProvider {

    // risorsa -> chi può farci cosa all'inizio
    Map<String, Profile> resources();
}
