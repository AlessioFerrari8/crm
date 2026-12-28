package app.crm.calendar;

import app.crm.entities.User;
import app.crm.repositories.UserRepository;
import app.crm.repositories.UserRoleRepository;
import app.crm.services.RecordsService;
import app.crm.services.SecretCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CalendarSyncServiceTest {

    @Mock private GoogleCalendarClient google;
    @Mock private CalendarAccountRepository accounts;
    @Mock private EventMappingRepository mappings;
    @Mock private OAuthStateRepository states;
    @Mock private SecretCipher cipher;
    @Mock private RecordsService recordsService;
    @Mock private UserRepository userRepository;
    @Mock private UserRoleRepository userRoleRepository;
    @Mock private app.crm.config.StartupGate startupGate;
    @Mock private app.crm.services.OutboundGate outboundGate;
    @Mock private app.crm.modules.ModuleService modules;
    @InjectMocks private CalendarSyncService service;

    private CalendarAccount account;

    @BeforeEach
    void setUp() {
        account = new CalendarAccount();
        account.setUserId(UUID.randomUUID());
        account.setAccessTokenEnc("cifrato");
        account.setAccessTokenExpiresAt(Instant.now().plusSeconds(600));
        account.setSyncToken("vecchio");
        User u = new User();
        u.setId(account.getUserId());
        lenient().when(modules.isTypeEnabled("calendar_event")).thenReturn(true);
        lenient().when(cipher.decrypt("cifrato")).thenReturn("token");
        when(userRepository.findById(account.getUserId())).thenReturn(Optional.of(u));
        lenient().when(userRoleRepository.findByUser_Id(account.getUserId())).thenReturn(List.of());
    }

    @Test
    void un_410_fa_ripartire_il_giro_da_capo() {
        when(google.events("token", "primary", "vecchio", null)).thenThrow(new GoogleCalendarClient.SyncTokenExpired());
        when(google.events("token", "primary", null, null))
                .thenReturn(new GoogleCalendarClient.Page(List.of(), null, "nuovo"));

        service.sync(account);

        assertThat(account.getSyncToken()).isEqualTo("nuovo");
    }

    // 410 anche sul giro completo: senza un limite il thread dello scheduler resterebbe qui per sempre
    @Test
    void un_410_ripetuto_non_gira_all_infinito() {
        when(google.events(any(), any(), any(), any())).thenThrow(new GoogleCalendarClient.SyncTokenExpired());

        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertThatThrownBy(() -> service.sync(account)).isInstanceOf(IllegalStateException.class));

        verify(google, times(2)).events(any(), any(), any(), any());
    }

    // chi è stato disattivato scriveva ancora nel CRM dal suo calendario
    @Test
    void il_calendario_di_un_utente_disattivato_non_si_legge() {
        userRepository.findById(account.getUserId()).orElseThrow().setActive(false);
        when(accounts.findByActiveTrue()).thenReturn(List.of(account));

        when(startupGate.isReady()).thenReturn(true);
        when(outboundGate.open()).thenReturn(true);

        service.syncAll();

        verifyNoInteractions(google);
    }
}
