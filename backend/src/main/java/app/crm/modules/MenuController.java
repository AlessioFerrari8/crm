package app.crm.modules;

import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.security.PermAction;
import app.crm.security.RequirePerm;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// "Metti in primo piano" e "Sposta in Altro". Il menu si legge con /api/auth/me
@RestController
@RequestMapping("/api/menu")
@RequiredArgsConstructor
public class MenuController {

    private final MenuService menuService;

    public record Place(@NotNull Boolean first) {
    }

    @PutMapping("/{id}")
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public MenuView move(@CurrentActor Actor actor, @PathVariable String id, @Valid @RequestBody Place body,
                         HttpServletRequest request) {
        return menuService.move(actor, id, body.first(), request.getRemoteAddr());
    }
}
