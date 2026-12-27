package it.northleap.backend.services;

import it.northleap.backend.AbstractIntegrationTest;
import it.northleap.backend.entities.MailboxConfig;
import it.northleap.backend.repositories.MailboxConfigRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

// il lock deve reggere sul database vero: con un mock l'UPDATE condizionata non la prova nessuno.
// Niente @Transactional sulla classe: acquire committa da solo, ed è proprio quello che si prova
class MailboxLockTest extends AbstractIntegrationTest {

    @Autowired private MailScannerService mailScannerService;
    @Autowired private MailboxConfigRepository mailboxConfigRepository;

    private MailboxConfig box;

    @BeforeEach
    void seed() {
        MailboxConfig m = new MailboxConfig();
        m.setLabel("Assistenza");
        m.setHost("imap.example.test");
        m.setUsername("supporto@example.test");
        m.setPasswordEnc("non-usata");
        m.setActive(false); // lo scheduler non deve provare a connettersi durante il test
        box = mailboxConfigRepository.save(m);
    }

    @AfterEach
    void cleanup() {
        mailboxConfigRepository.deleteById(box.getId());
    }

    @Test
    void la_seconda_scansione_non_prende_il_lock() {
        assertThat(mailScannerService.acquire(box.getId())).isPresent();
        assertThat(mailScannerService.acquire(box.getId())).isEmpty();
    }

    @Test
    void un_lock_scaduto_si_riprende() {
        box.setLockedUntil(Instant.now().minusSeconds(60));
        mailboxConfigRepository.save(box);

        assertThat(mailScannerService.acquire(box.getId())).isPresent();
    }

    // il caso della review: lo scheduler arriva con una copia caricata prima che "Scarica ora" finisse.
    // acquire deve restituire la riga di adesso, non quella vecchia
    @Test
    void dopo_il_lock_la_casella_e_quella_del_database() {
        MailboxConfig stale = mailboxConfigRepository.findById(box.getId()).orElseThrow();

        MailboxConfig fresh = mailboxConfigRepository.findById(box.getId()).orElseThrow();
        fresh.setLastUid(42);
        mailboxConfigRepository.save(fresh);

        MailboxConfig locked = mailScannerService.acquire(stale.getId()).orElseThrow();
        assertThat(locked.getLastUid()).isEqualTo(42);
        assertThat(locked.getLockedUntil()).isAfter(Instant.now());
    }

    // la scansione risalvava la riga letta all'inizio: la correzione fatta nel frattempo spariva
    @Test
    void la_scansione_non_annulla_una_correzione() {
        MailboxConfig scanning = mailScannerService.acquire(box.getId()).orElseThrow();
        MailboxConfig corrected = mailboxConfigRepository.findById(box.getId()).orElseThrow();
        corrected.setHost("imap.giusto.test");
        corrected.setPasswordEnc("nuova");
        mailboxConfigRepository.save(corrected);

        scanning.setLastUid(42);
        scanning.setUidValidity(7L);
        scanning.setLastError("irraggiungibile");
        mailScannerService.release(scanning);

        MailboxConfig after = mailboxConfigRepository.findById(box.getId()).orElseThrow();
        assertThat(after.getHost()).isEqualTo("imap.giusto.test");
        assertThat(after.getPasswordEnc()).isEqualTo("nuova");
        assertThat(after.getLastUid()).isEqualTo(42);
        assertThat(after.getUidValidity()).isEqualTo(7);
        assertThat(after.getLastError()).isEqualTo("irraggiungibile");
        assertThat(after.getLastScanAt()).isNotNull();
        assertThat(after.getLockedUntil()).isNull();
    }

    // un altro utente è un'altra casella: la posizione letta in quella di prima farebbe saltare la posta nuova
    @Test
    void la_posizione_di_un_altra_casella_non_si_scrive() {
        MailboxConfig scanning = mailScannerService.acquire(box.getId()).orElseThrow();
        MailboxConfig corrected = mailboxConfigRepository.findById(box.getId()).orElseThrow();
        corrected.setUsername("vendite@example.test");
        mailboxConfigRepository.save(corrected);

        scanning.setLastUid(42);
        mailScannerService.release(scanning);

        MailboxConfig after = mailboxConfigRepository.findById(box.getId()).orElseThrow();
        assertThat(after.getLastUid()).isZero();
        assertThat(after.getLastScanAt()).isNull();
        assertThat(after.getLockedUntil()).isNull();
    }
}
