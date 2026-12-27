package it.northleap.backend.services;

import it.northleap.backend.dtos.UpsertMailboxDto;
import it.northleap.backend.entities.MailboxConfig;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.repositories.MailboxConfigRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailboxServiceTest {

    @Mock private MailboxConfigRepository repository;
    @Mock private MailScannerService scanner;
    @Mock private ImapConnector connector;

    private final SecretCipher cipher = new SecretCipher("I/9Dwk79ZmEW8GfkJDE0w0EwqKHbH/hgMVpLv+VGEkw=", "");
    private MailboxService service;
    private MailboxConfig saved;

    @BeforeEach
    void setUp() {
        service = new MailboxService(repository, cipher, scanner, connector);
        saved = new MailboxConfig();
        saved.setId(UUID.randomUUID());
        saved.setHost("imap.example.test");
        saved.setPort(993);
        saved.setSsl(true);
        saved.setUsername("supporto");
        saved.setPasswordEnc(cipher.encrypt("vecchia"));
        when(repository.findById(saved.getId())).thenReturn(Optional.of(saved));
        lenient().when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private UpsertMailboxDto dto(String host, int port, boolean ssl, String password) {
        UpsertMailboxDto d = new UpsertMailboxDto();
        d.setLabel("Assistenza");
        d.setHost(host);
        d.setPort(port);
        d.setSsl(ssl);
        d.setUsername("supporto");
        d.setPassword(password);
        return d;
    }

    // con la password riusata bastava cambiare host e premere "Prova connessione" per farsela mandare
    @ParameterizedTest
    @CsvSource({"imap.evil.test,993,true", "imap.example.test,1993,true", "imap.example.test,993,false"})
    void cambiare_server_senza_la_password_e_rifiutato(String host, int port, boolean ssl) {
        assertThatThrownBy(() -> service.update(saved.getId(), dto(host, port, ssl, " ")))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("password");

        verify(repository, never()).save(any());
        assertThat(saved.getHost()).isEqualTo("imap.example.test");
    }

    @Test
    void cambiare_server_con_la_password_nuova_funziona() {
        service.update(saved.getId(), dto("imap.nuovo.test", 993, true, "nuova"));

        assertThat(saved.getHost()).isEqualTo("imap.nuovo.test");
        assertThat(cipher.decrypt(saved.getPasswordEnc())).isEqualTo("nuova");
    }

    @Test
    void cambiare_l_etichetta_non_chiede_la_password() {
        connectedAt(42);

        service.update(saved.getId(), dto("IMAP.example.test", 993, true, null));

        assertThat(saved.getLabel()).isEqualTo("Assistenza");
        assertThat(cipher.decrypt(saved.getPasswordEnc())).isEqualTo("vecchia");
        assertThat(saved.getLastUid()).isEqualTo(42);
        assertThat(saved.getUidValidity()).isEqualTo(1);
    }

    // un altro utente o un'altra cartella sono un'altra casella. uidValidity da sola non lo dice: alcuni server usano lo
    // stesso valore per tutti gli account, e si importerebbe lo storico di quello nuovo
    @ParameterizedTest
    @CsvSource({"vendite,INBOX", "supporto,Reclami"})
    void cambiare_utente_o_cartella_ricomincia_da_capo(String username, String folder) {
        connectedAt(42);
        UpsertMailboxDto d = dto("imap.example.test", 993, true, "nuova");
        d.setUsername(username);
        d.setFolder(folder);

        service.update(saved.getId(), d);

        assertThat(saved.getLastUid()).isZero();
        assertThat(saved.getUidValidity()).isNull();
        assertThat(saved.getLastScanAt()).isNull();
    }

    private void connectedAt(long lastUid) {
        saved.setLastUid(lastUid);
        saved.setUidValidity(1L);
        saved.setLastScanAt(Instant.now());
    }
}
