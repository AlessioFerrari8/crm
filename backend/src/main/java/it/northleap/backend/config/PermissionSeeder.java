package it.northleap.backend.config;

import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Permission;
import it.northleap.backend.entities.Role;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.repositories.PermissionRepository;
import it.northleap.backend.repositories.RoleRepository;
import it.northleap.backend.services.PermissionDefaultsService;
import it.northleap.backend.services.PermissionDefaultsService.Profile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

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

    // inject
    private final RoleRepository roleRepository;
    private final ObjectTypeRepository objectTypeRepository;
    private final PermissionRepository permissionRepository;
    private final PermissionDefaultsService defaults;
    private final ObjectProvider<PermissionResourceProvider> providers;

    @Override
    public void run(ApplicationArguments args) {
        List<String> objectTypeKeys = objectTypeRepository.findAll().stream().map(ObjectType::getKey).toList();

        tightenMember();
        PermissionDefaultsService.FIXED_RESOURCES.forEach(r -> defaults.ensure(r, Profile.ADMIN));
        providers.orderedStream().forEach(p -> p.resources().forEach(defaults::ensure));
        objectTypeKeys.forEach(key -> defaults.ensure(key, Profile.RECORDS));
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
                Permission now = PermissionDefaultsService.build(member, row.getResource(), Profile.RECORDS);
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
        if (PermissionDefaultsService.FIXED_RESOURCES.contains(row.getResource())) {
            Permission same = PermissionDefaultsService.build(member, row.getResource(), Profile.RECORDS);
            return row.isCanRead() == same.isCanRead() && row.isCanWrite() == same.isCanWrite()
                    && row.isCanExecute() == same.isCanExecute() && row.getScope() == same.getScope();
        }
        return row.isCanRead() && row.isCanWrite() && !row.isCanExecute() && row.getScope() == PermScope.ALL;
    }
}
