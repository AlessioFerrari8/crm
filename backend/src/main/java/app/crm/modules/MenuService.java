package app.crm.modules;

import app.crm.dtos.MeResponse;
import app.crm.dtos.ObjectTypeView;
import app.crm.entities.ObjectType;
import app.crm.entities.Workspace;
import app.crm.exceptions.ApiException;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.WorkspaceRepository;
import app.crm.security.Actor;
import app.crm.services.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

// Cosa sta in primo piano e cosa sotto "Altro". Si salva solo il primo piano: il resto è quello che è acceso, così un
// modulo riacceso o un tipo nuovo si trovano sempre
@Service
@RequiredArgsConstructor
public class MenuService {

    static final String HOME = "home";
    // sta sulla pagina del suo progetto: nel menu ci sarebbero due elenchi di cose da fare
    private static final String PROJECT_TASK = "project_task";
    private static final String PRODUCT = "product";

    private final WorkspaceRepository workspaces;
    private final ObjectTypeRepository objectTypes;
    private final ModuleService moduleService;
    private final AuditService auditService;
    private final RequestLanguage language;

    public MeResponse.Installation installation() {
        return workspaces.findTopByOrderByCreatedAtAsc()
                .map(w -> new MeResponse.Installation(w.isNewInstallation(), w.getSetupDoneAt() != null, w.getTrade()))
                .orElse(null);
    }

    // null: l'installazione c'era già e nessuno ha ancora semplificato il menu
    public MenuView menu() {
        List<String> chosen = workspaces.findTopByOrderByCreatedAtAsc().map(MenuService::chosen).orElse(null);
        return chosen == null ? null : view(chosen, moduleService.state(), Map.of());
    }

    @Transactional
    public MenuView move(Actor actor, String id, boolean first, String ip) {
        Workspace workspace = workspaces.findForUpdate().orElse(null);
        List<String> chosen = workspace == null ? null : chosen(workspace);
        if (chosen == null) throw new ApiException(HttpStatus.CONFLICT, "MENU_NOT_SIMPLE");
        MenuView now = view(chosen, moduleService.state(), Map.of());
        if (HOME.equals(id) || Stream.of(now.first(), now.other()).flatMap(List::stream).noneMatch(e -> e.id().equals(id))) {
            throw new ApiException(HttpStatus.NOT_FOUND, "MENU_ENTRY_NOT_FOUND", Map.of("id", id));
        }
        if (first == chosen.contains(id)) return now;
        List<String> changed = new ArrayList<>(chosen);
        if (first) changed.add(id);
        else changed.remove(id);
        workspace.setMenu(changed);
        auditService.log(actor, "update", "menu", id, Map.of("first", first), ip);
        return view(changed, moduleService.state(), Map.of());
    }

    // finché non si sceglie il mestiere un'installazione nuova ha il menu di "Altro"
    private static List<String> chosen(Workspace workspace) {
        if (workspace.getMenu() != null) return workspace.getMenu();
        return workspace.isNewInstallation() ? TradePresets.find(TradePresets.OTHER).menu() : null;
    }

    // names: i nomi che i tipi stanno per prendere, per mostrare il menu prima di confermarlo
    MenuView view(List<String> chosen, ModuleState state, Map<String, String> names) {
        Map<String, MenuView.Entry> entries = new LinkedHashMap<>();
        for (ObjectType type : objectTypes.findAllByOrderBySortOrderAscKeyAsc()) {
            if (isShown(type, state)) {
                String name = names.getOrDefault(type.getKey(), ObjectTypeView.pluralLabel(type, language.current()));
                entries.put(type.getKey(), new MenuView.Entry(type.getKey(), name));
            }
        }
        BuiltinModules.ALL.stream().filter(m -> !state.offModules().contains(m.key())).flatMap(m -> m.pages().stream())
                .forEach(page -> entries.put(page, new MenuView.Entry(page, null)));

        List<MenuView.Entry> first = new ArrayList<>();
        first.add(new MenuView.Entry(HOME, null));
        for (String id : chosen) {
            MenuView.Entry entry = entries.remove(id);
            if (entry != null) first.add(entry);
        }
        return new MenuView(first, List.copyOf(entries.values()));
    }

    private static boolean isShown(ObjectType type, ModuleState state) {
        if (!type.isEnabled() || !type.isMenuVisible() || state.offTypes().contains(type.getKey())) return false;
        return switch (type.getKey()) {
            case PROJECT_TASK -> false;
            // i prodotti ci sono sempre, ma servono a chi vende o ha un magazzino
            case PRODUCT -> !state.offModules().containsAll(List.of("quotes", "invoices", "stock"));
            default -> true;
        };
    }
}
