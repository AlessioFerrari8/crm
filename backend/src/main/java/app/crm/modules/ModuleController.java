package app.crm.modules;

import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.security.PermAction;
import app.crm.security.RequirePerm;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/modules")
@RequiredArgsConstructor
public class ModuleController {

    private final ModuleSwitchService switches;

    // cascade: spegne anche i moduli che hanno bisogno di questo
    public record OneSwitch(@NotNull Boolean enabled, Boolean cascade) {
    }

    public record ManySwitches(@NotEmpty Map<String, @NotNull Boolean> enabled) {
    }

    public record UndoRequest(@NotNull String undoToken) {
    }

    @GetMapping
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.READ)
    public List<ModuleView> list() {
        return switches.list();
    }

    @PutMapping("/{key}")
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public ModuleChange set(@CurrentActor Actor actor, @PathVariable String key, @Valid @RequestBody OneSwitch body,
                            HttpServletRequest request) {
        return switches.set(actor, Map.of(key, body.enabled()), Boolean.TRUE.equals(body.cascade()),
                request.getRemoteAddr());
    }

    @PutMapping
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public ModuleChange setMany(@CurrentActor Actor actor, @Valid @RequestBody ManySwitches body,
                                HttpServletRequest request) {
        return switches.set(actor, body.enabled(), false, request.getRemoteAddr());
    }

    @PostMapping("/undo")
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public ModuleChange undo(@CurrentActor Actor actor, @Valid @RequestBody UndoRequest body,
                             HttpServletRequest request) {
        return switches.undo(actor, body.undoToken(), request.getRemoteAddr());
    }
}
