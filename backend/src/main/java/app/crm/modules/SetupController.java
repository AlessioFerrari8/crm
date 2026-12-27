package app.crm.modules;

import app.crm.exceptions.RbacDeniedException;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import app.crm.security.CurrentActor;
import app.crm.security.PermAction;
import app.crm.security.RequirePerm;
import app.crm.services.RoleGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// Decide che cosa vede tutta l'azienda: solo il titolare, dal suo account
@RestController
@RequestMapping("/api/setup")
@RequiredArgsConstructor
public class SetupController {

    private final SetupService setup;
    private final RoleGuard roleGuard;

    public record UndoRequest(@NotNull String undoToken) {
    }

    @GetMapping
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public SetupStatus status(@CurrentActor Actor actor) {
        assertOwner(actor);
        return setup.status();
    }

    // non scrive niente
    @PostMapping("/proposal")
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public SetupProposal propose(@CurrentActor Actor actor, @Valid @RequestBody SetupAnswers answers) {
        assertOwner(actor);
        return setup.propose(answers);
    }

    @PostMapping
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public SetupStatus run(@CurrentActor Actor actor, @Valid @RequestBody SetupAnswers answers, HttpServletRequest request) {
        assertOwner(actor);
        setup.run(actor, answers, request.getRemoteAddr());
        return setup.status();
    }

    // "Semplifica il menu"
    @PostMapping("/simplify")
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public SetupService.Simplified simplify(@CurrentActor Actor actor, @Valid @RequestBody SetupAnswers answers,
                                            HttpServletRequest request) {
        assertOwner(actor);
        return setup.simplify(actor, answers, request.getRemoteAddr());
    }

    @PostMapping("/undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm(resource = ModulePermission.RESOURCE, action = PermAction.WRITE)
    public void undo(@CurrentActor Actor actor, @Valid @RequestBody UndoRequest body, HttpServletRequest request) {
        assertOwner(actor);
        setup.undo(actor, body.undoToken(), request.getRemoteAddr());
    }

    private void assertOwner(Actor actor) {
        if (actor.type() != ActorType.USER || !roleGuard.isOwner(actor)) throw new RbacDeniedException();
    }
}
