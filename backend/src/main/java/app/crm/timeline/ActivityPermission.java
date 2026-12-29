package app.crm.timeline;

import app.crm.config.PermissionResourceProvider;
import app.crm.services.PermissionDefaultsService.Profile;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class ActivityPermission implements PermissionResourceProvider {

    public static final String RESOURCE = "activity";

    @Override
    public Map<String, Profile> resources() {
        return Map.of(RESOURCE, Profile.RECORDS);
    }
}
