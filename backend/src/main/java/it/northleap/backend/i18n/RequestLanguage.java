package it.northleap.backend.i18n;

import it.northleap.backend.entities.UserPreference;
import it.northleap.backend.repositories.UserPreferenceRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;

// la lingua in cui rispondere: quella chiesta dalla richiesta, poi quella scelta dall'utente, poi l'italiano
@Component
@RequiredArgsConstructor
public class RequestLanguage {

    public static final String DEFAULT = "it";
    private static final Set<String> SUPPORTED = Set.of("it", "en");
    private static final String ATTRIBUTE = RequestLanguage.class.getName();

    private final UserPreferenceRepository preferences;

    // fuori da una richiesta (lavori in sottofondo) è sempre l'italiano
    public String current() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? of(attributes.getRequest()) : DEFAULT;
    }

    private String of(HttpServletRequest request) {
        if (request.getAttribute(ATTRIBUTE) instanceof String known) return known;
        String language = fromHeader(request);
        if (language == null) language = fromPreference(request);
        if (language == null) language = DEFAULT;
        request.setAttribute(ATTRIBUTE, language);
        return language;
    }

    // null se l'intestazione manca o chiede solo lingue che non abbiamo
    public static String fromHeader(HttpServletRequest request) {
        if (request.getHeader(HttpHeaders.ACCEPT_LANGUAGE) == null) return null;
        return Collections.list(request.getLocales()).stream().map(Locale::getLanguage)
                .filter(SUPPORTED::contains).findFirst().orElse(null);
    }

    private String fromPreference(HttpServletRequest request) {
        if (!(request.getAttribute(Actor.REQUEST_ATTRIBUTE) instanceof Actor actor) || actor.type() != ActorType.USER) {
            return null;
        }
        return preferences.findById(actor.id()).map(UserPreference::getLocale).filter(SUPPORTED::contains).orElse(null);
    }
}
