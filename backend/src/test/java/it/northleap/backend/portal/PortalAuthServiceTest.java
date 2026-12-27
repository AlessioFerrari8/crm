package it.northleap.backend.portal;

import it.northleap.backend.services.RecordAccessService;
import it.northleap.backend.services.RoleGuard;
import it.northleap.backend.security.AttemptGuard;
import it.northleap.backend.services.EmailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PortalAuthServiceTest {

    @Mock private PortalUserRepository users;
    @Mock private RecordAccessService recordAccess;
    @Mock private RoleGuard roleGuard;
    @Mock private PasswordEncoder encoder;
    @Mock private EmailService emailService;

    private static PortalUser customer(String hash, boolean active) {
        PortalUser u = new PortalUser();
        u.setPasswordHash(hash);
        u.setActive(active);
        return u;
    }

    // se bcrypt lavora solo quando l'account esiste, il tempo di risposta dice chi è cliente
    @Test
    void thePasswordIsHashedEvenWhenThereIsNoAccount() {
        when(encoder.encode(anyString())).thenReturn("hash-di-nessuno");
        when(users.findByEmailIgnoreCase("sconosciuto@cliente.com")).thenReturn(Optional.empty());
        when(users.findByEmailIgnoreCase("invitato@cliente.com")).thenReturn(Optional.of(customer(null, true)));
        when(users.findByEmailIgnoreCase("disattivato@cliente.com")).thenReturn(Optional.of(customer("hash-vero", false)));
        PortalAuthService service = new PortalAuthService(users, recordAccess, roleGuard, encoder, emailService, new AttemptGuard());

        for (String who : new String[]{"sconosciuto", "invitato", "disattivato"}) {
            ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.login(who + "@cliente.com", "pw-" + who, "10.0.0.1"));
            assertEquals(HttpStatus.UNAUTHORIZED, e.getStatusCode());
            verify(encoder).matches("pw-" + who, "hash-di-nessuno");
        }
    }
}
