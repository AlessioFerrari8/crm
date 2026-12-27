package app.crm.modules;

import java.time.Instant;
import java.util.List;

// l'elenco dopo la modifica. undoToken è null quando non è cambiato niente
public record ModuleChange(List<ModuleView> modules, String undoToken, Instant undoExpiresAt) {
}
