package app.crm.modules;

import app.crm.config.PermissionResourceProvider;
import app.crm.services.PermissionDefaultsService.Profile;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class ModulePermission implements PermissionResourceProvider {

    public static final String RESOURCE = "module";

    @Override
    public Map<String, Profile> resources() {
        return Map.of(RESOURCE, Profile.ADMIN);
    }
}
