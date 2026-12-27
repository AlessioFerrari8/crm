package app.crm.security;

import app.crm.modules.RequireModule;
import app.crm.modules.ModuleService;
import app.crm.exceptions.RbacDeniedException;
import app.crm.services.RbacService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

// Equivalente Spring del RbacGuard NestJS: legge @RequirePerm sul metodo, risolve l'Actor
// (popolato da JwtAuthenticationFilter come request attribute) e chiama RbacService.resolve
@Component
@RequiredArgsConstructor
public class RbacInterceptor implements HandlerInterceptor {

    private static final String RESOLVED_SCOPE_ATTRIBUTE = "rbac.scope";

    private final RbacService rbacService;
    private final ModuleService moduleService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        RequireModule module = handlerMethod.getBeanType().getAnnotation(RequireModule.class);
        if (module != null) {
            moduleService.assertEnabled(module.value());
        }

        RequirePerm requirePerm = handlerMethod.getMethodAnnotation(RequirePerm.class);
        if (requirePerm == null) {
            return true;
        }

        Actor actor = (Actor) request.getAttribute(Actor.REQUEST_ATTRIBUTE);
        if (actor == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Accesso richiesto");
        }

        RbacService.Resolution resolution = rbacService.resolve(actor.roleIds(), requirePerm.resource(), requirePerm.action());
        if (!resolution.allowed()) {
            throw new RbacDeniedException();
        }

        // lo scope risolto viene esposto per filtri record-level (OWN) usati a valle, Fase 3
        request.setAttribute(RESOLVED_SCOPE_ATTRIBUTE, resolution.scope());
        return true;
    }
}
