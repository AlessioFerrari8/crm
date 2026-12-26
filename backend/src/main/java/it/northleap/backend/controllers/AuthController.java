package it.northleap.backend.controllers;

import it.northleap.backend.dtos.*;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.security.AuthCookieService;
import it.northleap.backend.security.IssuedTokens;
import it.northleap.backend.security.UserPrincipal;
import it.northleap.backend.services.AuthService;
import it.northleap.backend.services.MfaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final AuthCookieService authCookieService;
    private final MfaService mfaService;

    // dice se il workspace è già stato configurato
    @GetMapping("/status")
    public ResponseEntity<StatusResponse> status() {
        return ResponseEntity.ok(authService.status());
    }

    // crea il primo workspace + utente owner, si blocca da solo dopo il primo uso
    @PostMapping("/onboarding")
    public ResponseEntity<AuthResponse> onboarding(@Valid @RequestBody OnboardingRequest request, HttpServletRequest httpRequest) {
        return withTokenCookies(authService.onboarding(request, httpRequest));
    }

    // registrazione pubblica: crea un utente "member". 403 se REGISTRATION_ENABLED=false. Con la verifica email risponde
    // 202 e non imposta cookie; senza, logga come prima
    @PostMapping("/register")
    public ResponseEntity<Object> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        AuthService.RegisterOutcome outcome = authService.register(request, httpRequest);
        if (outcome.tokens() == null) {
            return ResponseEntity.accepted().body(new RegisterResponse(true));
        }
        return ResponseEntity.ok()
                .headers(cookieHeaders(outcome.tokens()))
                .body(outcome.tokens().body());
    }

    // conferma dell'email dal link ricevuto: pubblico, il token e' la prova
    @PostMapping("/verify-email")
    public ResponseEntity<Void> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        authService.verifyEmail(request);
        return ResponseEntity.noContent().build();
    }

    // rinvia il link: 204 sempre, anche se l'email non esiste (nessun oracolo)
    @PostMapping("/resend-verification")
    public ResponseEntity<Void> resendVerification(@Valid @RequestBody ResendVerificationRequest request) {
        authService.resendVerification(request);
        return ResponseEntity.noContent().build();
    }

    // metodo login
    @PostMapping("/login")
    public ResponseEntity<Object> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        AuthService.LoginOutcome outcome = authService.login(request, httpRequest);
        if (outcome.mfaToken() != null) {
            // 200 con la sfida: nessun Set-Cookie, nessuna Session creata
            return ResponseEntity.ok(new MfaChallengeResponse(true, outcome.mfaToken()));
        }
        return ResponseEntity.ok()
                .headers(cookieHeaders(outcome.tokens()))
                .body(outcome.tokens().body());
    }

    // pubblico: arriva senza cookie
    @PostMapping("/mfa/verify")
    public ResponseEntity<AuthResponse> verifyMfa(@Valid @RequestBody MfaVerifyDto dto, HttpServletRequest httpServletRequest) {
        return withTokenCookies(authService.verifyMfa(dto, httpServletRequest));
    }

    @PostMapping("/mfa/setup")
    public ResponseEntity<MfaSetupResponse> setupMfa(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        return ResponseEntity.ok(mfaService.setup(userId(userPrincipal)));
    }

    // i dieci codici di recupero si vedono qui, una volta sola
    @PostMapping("/mfa/activate")
    public ResponseEntity<List<String>> activateMfa(@AuthenticationPrincipal UserPrincipal userPrincipal,
                                                    @Valid @RequestBody MfaCodeDto dto) {
        return ResponseEntity.ok(mfaService.activate(userId(userPrincipal), dto.code()));
    }

    @DeleteMapping("/mfa")
    public ResponseEntity<Void> disableMfa(@AuthenticationPrincipal UserPrincipal userPrincipal,
                                           @Valid @RequestBody MfaDisableDto dto) {
        mfaService.disable(userId(userPrincipal), dto.password());
        return ResponseEntity.noContent().build();
    }

    // rinnova access+refresh token, ruotando la sessione - il refresh token arriva dal cookie,
    // mai dal body (vedi AuthCookieService)
    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = AuthCookieService.REFRESH_COOKIE_NAME, required = false) String refreshToken
    ) {
        return withTokenCookies(authService.refresh(refreshToken));
    }

    // revoca la sessione associata al refresh token nel cookie, poi cancella entrambi i cookie
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = AuthCookieService.REFRESH_COOKIE_NAME, required = false) String refreshToken
    ) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, authCookieService.clearAccessTokenCookie().toString())
                .header(HttpHeaders.SET_COOKIE, authCookieService.clearRefreshTokenCookie().toString())
                .build();
    }

    // utente corrente con i suoi ruoli
    @GetMapping("/me")
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authService.me(principal));
    }

    // cambio password self-service (richiede la password attuale); la sessione corrente resta
    // viva (individuata dal cookie refresh), le altre vengono revocate
    @PatchMapping("/password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @CookieValue(name = AuthCookieService.REFRESH_COOKIE_NAME, required = false) String refreshToken,
            @Valid @RequestBody ChangePasswordDto dto
    ) {
        authService.changePassword(principal, dto.getCurrentPassword(), dto.getNewPassword(), refreshToken);
        return ResponseEntity.noContent().build();
    }

    private HttpHeaders cookieHeaders(IssuedTokens tokens) {
        HttpHeaders h = new HttpHeaders();
        h.add(HttpHeaders.SET_COOKIE, authCookieService.accessTokenCookie(tokens.accessToken()).toString());
        h.add(HttpHeaders.SET_COOKIE, authCookieService.refreshTokenCookie(tokens.refreshToken()).toString());
        return h;
    }

    // null = richiesta con X-Api-Key: una chiave non ha né password né secondo fattore
    private static UUID userId(UserPrincipal principal) {
        if (principal == null) {
            throw new BadRequestException("Questo endpoint richiede un utente autenticato via JWT, non una API key");
        }
        return principal.getUser().getId();
    }

    private ResponseEntity<AuthResponse> withTokenCookies(IssuedTokens tokens) {
        return ResponseEntity.ok().headers(cookieHeaders(tokens)).body(tokens.body());
    }

}
