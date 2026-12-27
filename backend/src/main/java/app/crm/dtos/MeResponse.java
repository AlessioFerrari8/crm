package app.crm.dtos;

import app.crm.entities.PermScope;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record MeResponse(
    UUID userId,
    String email,
    String name,
    String avatarUrl,
    List<String> roles,
    boolean mfaEnabled,
    // risorsa -> che cosa può fare. Una risorsa assente vuol dire niente
    Map<String, Access> permissions,
    // null = quella del browser
    String locale,
    List<String> disabledModules
) {
    public record Access(boolean read, boolean write, boolean execute, PermScope scope) {
    }
}
