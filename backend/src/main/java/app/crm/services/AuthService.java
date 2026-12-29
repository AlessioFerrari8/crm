package app.crm.services;

import org.springframework.http.HttpStatus;
import app.crm.exceptions.ApiException;
import app.crm.modules.MenuService;
import app.crm.modules.ModuleService;
import app.crm.dtos.*;
import app.crm.entities.Role;
import app.crm.entities.Session;
import app.crm.entities.User;
import app.crm.entities.UserPreference;
import app.crm.entities.UserRole;
import app.crm.entities.UserRoleId;
import app.crm.entities.Workspace;
import app.crm.events.TokensRevoked;
import app.crm.exceptions.*;
import app.crm.exceptions.NotFoundException;
import app.crm.repositories.RoleRepository;
import app.crm.repositories.SessionRepository;
import app.crm.repositories.UserPreferenceRepository;
import app.crm.repositories.UserRepository;
import app.crm.repositories.UserRoleRepository;
import app.crm.repositories.WorkspaceRepository;
import app.crm.security.AttemptGuard;
import app.crm.security.IssuedTokens;
import app.crm.security.JwtService;
import app.crm.security.RateLimitFilter;
import app.crm.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    // ruolo assegnato a chi si registra da solo (seminato da RoleSeeder)
    private static final String SELF_REGISTER_ROLE = "member";

    private static SecureRandom RANDOM = new SecureRandom();
    private static final int VERIFICATION_HOURS = 24;
    // per quanto un refresh token già usato vale ancora: il tempo di due richieste partite insieme
    private static final Duration REFRESH_OVERLAP = Duration.ofSeconds(10);

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final WorkspaceRepository workspaceRepository;
    private final SessionRepository sessionRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final ApplicationEventPublisher events;
    private final PasswordEncoder passwordEncoder;
    private final MfaService mfaService;

    private final EmailService emailService;
    private final AttemptGuard attemptGuard;
    private final RbacService rbacService;
    private final ModuleService moduleService;
    private final MenuService menuService;
    private final UserPreferenceRepository userPreferenceRepository;

    // origin del frontend: finisce nel link della mail (stessa proprietà di UserService)
    @Value("${app.name}")
    private String appName;

    @Value("${app.frontend.base-url:http://localhost:4200}")
    private String frontendBaseUrl;

    // non final, come registrationEnabled: in AuthServiceTest resta false, quindi i test della registrazione che non
    // toccano la mail continuano a funzionare senza stub; Spring lo inietta da env (default true)
    @Value("${app.registration.require-email-verification:true}")
    private boolean requireEmailVerification;

    // non final di proposito: @RequiredArgsConstructor non lo mette nel costruttore, quindi AuthServiceTest continua
    // a costruire il service con 9 argomenti; Spring lo inietta da env
    @Value("${app.registration.enabled:false}")
    private boolean registrationEnabled;

    // su un'istanza già raggiungibile da fuori il primo che arriva diventa owner. Con APP_SETUP_TOKEN valorizzato serve
    // anche questo segreto; vuoto (default) = come prima
    @Value("${app.setup.token:}")
    private String setupToken;

    public StatusResponse status() {
        boolean onboarded = isOnboarded();
        return new StatusResponse(onboarded, onboarded && registrationEnabled, !onboarded && setupTokenRequired());
    }

    @Transactional
    public IssuedTokens onboarding(OnboardingRequest request, HttpServletRequest httpRequest) {
        workspaceRepository.lockOnboarding();
        if (isOnboarded()) {
            throw new WorkspaceAlreadyOnboardedException();
        }
        // si confrontano gli hash: così il tempo di risposta non dice quanti caratteri sono giusti
        if (setupTokenRequired() && (request.setupToken() == null
                || !HashUtil.sha256Hex(setupToken).equals(HashUtil.sha256Hex(request.setupToken())))) {
            throw new RbacDeniedException("Token di configurazione mancante o errato");
        }

        Workspace workspace = new Workspace();
        workspace.setName(request.workspaceName());
        workspace.setOnboarded(true);
        workspace.setNewInstallation(true);
        workspaceRepository.save(workspace);

        User user = new User();
        user.setEmail(request.email().trim().toLowerCase());
        user.setName(request.name());
        PasswordPolicy.assertValid(request.password());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setActive(true);
        userRepository.save(user);

        Role ownerRole = roleRepository.findByKey("owner")
                .orElseThrow(() -> new IllegalStateException("Role 'owner' not seeded"));
        UserRole userRole = new UserRole();
        userRole.setId(new UserRoleId(user.getId(), ownerRole.getId()));
        userRole.setUser(user);
        userRole.setRole(ownerRole);
        userRoleRepository.save(userRole);

        return issueTokens(user, httpRequest.getHeader("User-Agent"), httpRequest.getRemoteAddr());
    }

    public record RegisterOutcome(IssuedTokens tokens) { }

    // registrazione pubblica: crea un utente "member" nel workspace che esiste già. Non crea un workspace nuovo (il modello
    // dati ne ha uno solo): chi si registra lavora sui propri record, il resto lo apre un amministratore (PermissionSeeder)
    @Transactional
    public RegisterOutcome register(RegisterRequest request, HttpServletRequest httpRequest) {
        if (!registrationEnabled) {
            throw new RegistrationClosedException();
        }
        if (!isOnboarded()) {
            throw new BadRequestException("Workspace non ancora configurato: completa prima l'onboarding");
        }
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new BadRequestException("Utente già esistente", ErrorCodes.EMAIL_TAKEN);
        }
        PasswordPolicy.assertValid(request.password());

        // fail closed: senza posta funzionante nessuno potrebbe mai confermare, meglio rifiutare subito
        if (requireEmailVerification && !emailService.isConfigured()) {
            throw new BadRequestException("Registrazione temporaneamente non disponibile: invio email non configurato");
        }

        Role role = roleRepository.findByKey(SELF_REGISTER_ROLE)
                .orElseThrow(() -> new IllegalStateException("Role '" + SELF_REGISTER_ROLE + "' not seeded"));

        User user = new User();
        user.setEmail(email);
        user.setName(request.name().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setActive(true);
        user.setEmailVerified(!requireEmailVerification);
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // due registrazioni con la stessa email nello stesso istante: vince la prima
            throw new BadRequestException("Utente già esistente", ErrorCodes.EMAIL_TAKEN);
        }

        UserRole userRole = new UserRole();
        userRole.setId(new UserRoleId(user.getId(), role.getId()));
        userRole.setUser(user);
        userRole.setRole(role);
        userRoleRepository.save(userRole);

        if (requireEmailVerification) {
            // se l'invio fallisce l'eccezione fa il rollback: l'utente non resta a meta'
            if (!sendVerificationEmail(user)) {
                throw new BadRequestException("Impossibile inviare l'email di conferma: riprova tra poco");
            }
            return new RegisterOutcome(null);
        }
        return new RegisterOutcome(issueTokens(user, httpRequest.getHeader("User-Agent"), httpRequest.getRemoteAddr()));
    }

    // conferma l'indirizzo: il token si cerca per hash, scade e si consuma
    @Transactional
    public void verifyEmail(VerifyEmailRequest request) {
        User user = userRepository.findByVerificationTokenHash(HashUtil.sha256Hex(request.token()))
                .filter(u -> u.getVerificationExpiresAt() != null && u.getVerificationExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> new BadRequestException("Link non valido o scaduto", ErrorCodes.VERIFICATION_INVALID));
        user.setEmailVerified(true);
        user.setVerificationTokenHash(null);
        user.setVerificationExpiresAt(null);
        userRepository.save(user);
    }

    // rinvia il link. Non dice mai se l'email esiste o è già verificata (stessa risposta per tutti): il token
    // precedente viene sostituito
    @Transactional
    public void resendVerification(ResendVerificationRequest request) {
        if (!requireEmailVerification || !emailService.isConfigured()) {
            return;
        }
        userRepository.findByEmailIgnoreCase(request.email().trim())
                .filter(u -> !u.isEmailVerified())
                // pausa di 60 secondi: la scadenza e' "invio + 24h", quindi se mancano ancora quasi 24h
                // l'ultima mail e' di meno di un minuto fa
                .filter(u -> u.getVerificationExpiresAt() == null
                        || u.getVerificationExpiresAt().isBefore(
                        Instant.now().plus(VERIFICATION_HOURS, ChronoUnit.HOURS).minusSeconds(60)))
                .ifPresent(this::sendVerificationEmail);
    }

    // genera un token nuovo, ne salva l'hash e manda il link. false = la mail non e' partita
    private boolean sendVerificationEmail(User user) {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);

        user.setVerificationTokenHash(HashUtil.sha256Hex(token));
        user.setVerificationExpiresAt(Instant.now().plus(VERIFICATION_HOURS, ChronoUnit.HOURS));
        userRepository.save(user);

        String link = frontendBaseUrl + "/verify?token=" + token;
        // il nome lo ha scelto chi si registra: in una mail HTML va escapato
        String html = """
                <p>Ciao %s,</p>
                <p>conferma il tuo indirizzo email per entrare in %s:</p>
                <p><a href="%s">Conferma l'email</a></p>
                <p>Il link scade tra %d ore. Se non sei stato tu a registrarti, ignora questa email.</p>
                """.formatted(HtmlUtils.htmlEscape(user.getName()), HtmlUtils.htmlEscape(appName), link, VERIFICATION_HOURS);
        return emailService.send(user.getEmail(), "Conferma il tuo indirizzo email · " + appName, html);
    }


    public record LoginOutcome(IssuedTokens tokens, String mfaToken) { }

    public LoginOutcome login(LoginRequest request, HttpServletRequest httpRequest) {
        String attempts = AttemptGuard.login(request.email());
        String client = RateLimitFilter.client(httpRequest);
        attemptGuard.attempt(attempts, client);
        var authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email(), request.password())
        );
        attemptGuard.clear(attempts, client);

        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
        User user = userPrincipal.getUser();

        // password giusta, ma indirizzo non confermato: nessun token, nemmeno la sfida MFA
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException();
        }

        // la password è giusta, ma da sola non basta più
        if (user.isMfaEnabled()) {
            return new LoginOutcome(null, jwtService.generateMfaToken(user));
        }

        return new LoginOutcome(
                issueTokens(user, httpRequest.getHeader("User-Agent"), httpRequest.getRemoteAddr()), null);
    }

    // qui nascono i cookie e la Session
    @Transactional
    public IssuedTokens verifyMfa(MfaVerifyDto dto, HttpServletRequest httpServletRequest) {
        UUID userId;
        try {
            userId = jwtService.extractUserIdFromMfaToken(dto.mfaToken());
        } catch (Exception e) {
            // scaduto, manomesso o di tipo sbagliato: un solo messaggio
            throw new ApiException(HttpStatus.BAD_REQUEST, "MFA_CHALLENGE_EXPIRED");
        }
        // fra i due passi del login l'utente può essere stato disattivato, aver cambiato password o spento il secondo fattore
        // Col lock: due richieste insieme con lo stesso codice passerebbero entrambe l'anti-replay
        User user = userRepository.findForUpdate(userId)
                .filter(u -> u.isActive() && u.isMfaEnabled() && u.getTokenVersion() == jwtService.extractVersion(dto.mfaToken()))
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "MFA_CHALLENGE_EXPIRED"));

        attemptGuard.attempt(AttemptGuard.secondFactor(userId));
        mfaService.assertSecondFactor(user, dto.code(), dto.recoveryCode());
        attemptGuard.clear(AttemptGuard.secondFactor(userId));

        return issueTokens(user, httpServletRequest.getHeader("User-Agent"),
                httpServletRequest.getRemoteAddr());
    }

    // ogni refresh token vale una volta sola: il refresh chiude la sessione e ne apre una nuova nella stessa famiglia.
    // Uno già usato che ricompare è stato copiato, e non si sa quale dei due sia il ladro: si chiude tutta la famiglia.
    // noRollbackFor: il 401 che ne segue non deve annullare la revoca
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public IssuedTokens refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }

        UUID userId;
        try {
            userId = UUID.fromString(jwtService.extractUserIdFromRefresh(refreshToken));
        } catch (Exception e) {
            throw new InvalidRefreshTokenException();
        }

        // prima il lock sull'utente, poi la lettura della sessione: così si legge quello che ha scritto chi era in fila prima
        User user = userRepository.findForUpdate(userId)
                .filter(User::isActive)
                .orElseThrow(InvalidRefreshTokenException::new);
        Session session = sessionRepository.findByRefreshHash(jwtService.hashToken(refreshToken))
                .orElseThrow(InvalidRefreshTokenException::new);

        Instant now = Instant.now();
        if (session.getExpiresAt().isBefore(now)) {
            throw new InvalidRefreshTokenException();
        }
        UUID family = family(session);
        if (session.getRevokedAt() == null) {
            session.setFamilyId(family);
            session.setRotatedAt(now);
            session.setRevokedAt(now);
            sessionRepository.save(session);
        } else if (session.getRotatedAt() == null || !sessionRepository.existsByFamilyIdAndRevokedAtIsNull(family)) {
            // chiusa da un logout, da un cambio password o da un amministratore
            throw new InvalidRefreshTokenException();
        } else if (session.getRotatedAt().isBefore(now.minus(REFRESH_OVERLAP))) {
            log.warn("Refresh token già usato ripresentato: chiuso l'accesso {} dell'utente {}", family, userId);
            sessionRepository.revokeFamily(family, now);
            user.revokeTokens();
            events.publishEvent(new TokensRevoked(user.getId()));
            throw new InvalidRefreshTokenException();
        }
        // altrimenti è appena stato usato: due schede si sono svegliate insieme, la seconda riceve una sessione sua

        return issueTokens(user, session.getUserAgent(), session.getIp(), family);
    }

    // una riga scritta prima che esistessero le famiglie ne fonda una con il proprio id
    private static UUID family(Session session) {
        return session.getFamilyId() != null ? session.getFamilyId() : session.getId();
    }

    @Transactional
    public void logout(String refreshToken) {
        // niente cookie -> niente sessione da revocare, no-op silenzioso (stesso trattamento di
        // NotificationService.markRead per un id che non combacia: non e' un errore del client)
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        String hash = jwtService.hashToken(refreshToken);
        sessionRepository.findByRefreshHash(hash).ifPresent(session -> {
            if (session.getRevokedAt() == null) {
                session.setRevokedAt(Instant.now());
                sessionRepository.save(session);
            }
            // e i token gemelli nati dallo stesso login
            sessionRepository.revokeFamily(family(session), Instant.now());
        });
    }

    // cambio password self-service: verifica la password attuale, applica la policy, chiude TUTTE le sessioni (anche
    // quella corrente, che può essere stata copiata) e ne apre una nuova per questo browser: l'utente resta dentro
    @Transactional
    public IssuedTokens changePassword(UserPrincipal principal, String currentPassword, String newPassword, HttpServletRequest httpRequest) {
        if (principal == null) {
            throw new BadRequestException("Questo endpoint richiede un utente autenticato via JWT, non una API key");
        }
        // riletto qui: quello nel principal l'ha caricato il filtro, fuori da questa transazione
        User user = userRepository.findForUpdate(principal.getUser().getId())
                .orElseThrow(() -> new NotFoundException("Utente non trovato"));
        attemptGuard.attempt(AttemptGuard.currentPassword(user.getId()));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BadRequestException("La password attuale non è corretta", ErrorCodes.CURRENT_PASSWORD_INVALID);
        }
        attemptGuard.clear(AttemptGuard.currentPassword(user.getId()));
        PasswordPolicy.assertValid(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.revokeTokens();
        events.publishEvent(new TokensRevoked(user.getId()));
        userRepository.save(user);

        Instant now = Instant.now();
        List<Session> sessions = sessionRepository.findByUser_IdAndRevokedAtIsNull(user.getId());
        sessions.forEach(session -> session.setRevokedAt(now));
        sessionRepository.saveAll(sessions);

        return issueTokens(user, httpRequest.getHeader("User-Agent"), httpRequest.getRemoteAddr());
    }

    public MeResponse me(UserPrincipal principal) {
        // principal e' null quando la richiesta e' autenticata via X-Api-Key invece che JWT
        // (Actor != UserPrincipal, vedi 02-RBAC.md) - @AuthenticationPrincipal non lancia da
        // solo se il tipo non combacia, torna null silenziosamente; senza questo controllo
        // principal.getUser() sotto andava in NullPointerException non gestita (trovato in
        // smoke test live, risultava in un 500 invece di un 400 pulito)
        if (principal == null) {
            throw new BadRequestException("Questo endpoint richiede un utente autenticato via JWT, non una API key");
        }
        User user = principal.getUser();
        List<Role> roles = userRoleRepository.findByUser_Id(user.getId()).stream().map(UserRole::getRole).toList();
        return new MeResponse(user.getId(), user.getEmail(), user.getName(), user.getAvatarUrl(),
                roles.stream().map(Role::getKey).toList(), user.isMfaEnabled(),
                rbacService.all(roles.stream().map(Role::getId).toList()),
                userPreferenceRepository.findById(user.getId()).map(UserPreference::getLocale).orElse(null),
                moduleService.disabledKeys(), menuService.installation(), menuService.menu());
    }

    private boolean setupTokenRequired() {
        return setupToken != null && !setupToken.isBlank();
    }

    private boolean isOnboarded() {
        return workspaceRepository.findTopByOrderByCreatedAtAsc()
                .map(Workspace::isOnboarded)
                .orElse(false);
    }

    private IssuedTokens issueTokens(User user, String userAgent, String ip) {
        return issueTokens(user, userAgent, ip, UUID.randomUUID());
    }

    private IssuedTokens issueTokens(User user, String userAgent, String ip, UUID familyId) {
        UserPrincipal principal = new UserPrincipal(user);
        String accessToken = jwtService.generateAccessToken(principal);
        String refreshToken = jwtService.generateRefreshToken(user);

        Session session = new Session();
        session.setUser(user);
        session.setRefreshHash(jwtService.hashToken(refreshToken));
        session.setUserAgent(userAgent);
        session.setIp(ip);
        session.setFamilyId(familyId);
        session.setExpiresAt(jwtService.extractRefreshExpiration(refreshToken).toInstant());
        sessionRepository.save(session);

        // dopo aver scritto la sessione, non prima: chi disattiva l'utente o gli cambia la password in questo istante o vede
        // già la sessione (e la revoca), o fa trovare zero righe a questo UPDATE
        if (userRepository.confirmLogin(user.getId(), user.getTokenVersion(), Instant.now()) == 0) {
            sessionRepository.delete(session);
            throw new BadCredentialsException("L'utente è cambiato durante l'accesso");
        }

        AuthResponse body = new AuthResponse(user.getId(), user.getEmail(), user.getName());
        return new IssuedTokens(accessToken, refreshToken, body);
    }
}
