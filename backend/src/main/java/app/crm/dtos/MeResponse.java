package app.crm.dtos;

import app.crm.entities.PermScope;
import app.crm.modules.MenuView;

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
    List<String> disabledModules,
    Installation installation,
    // null = nessuno l'ha ancora semplificato, valgono i gruppi di prima
    MenuView menu
) {
    // fresh: nata con la configurazione guidata, che setupDone dice se è finita. trade: il mestiere scelto, o null
    public record Installation(boolean fresh, boolean setupDone, String trade) {
    }

    public record Access(boolean read, boolean write, boolean execute, PermScope scope) {
    }
}
