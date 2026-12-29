package app.crm.services;

import app.crm.dtos.MailboxDto;
import app.crm.dtos.UpsertMailboxDto;
import app.crm.entities.MailboxConfig;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.BadRequestException;
import app.crm.exceptions.NotFoundException;
import app.crm.repositories.MailboxConfigRepository;
import jakarta.mail.Folder;
import jakarta.mail.Store;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class MailboxService {

    private final MailboxConfigRepository mailboxConfigRepository;
    private final SecretCipher secretCipher;
    private final MailScannerService mailScannerService;
    private final OutboundGate outboundGate;
    private final ImapConnector imapConnector;

    public List<MailboxDto> list() {
        return mailboxConfigRepository.findAll().stream().map(MailboxDto::of).toList();
    }

    @Transactional
    public MailboxDto create(UpsertMailboxDto dto) {
        if (dto.getPassword() == null || dto.getPassword().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MAILBOX_PASSWORD_REQUIRED");
        }
        MailboxConfig m = new MailboxConfig();
        apply(m, dto);
        return MailboxDto.of(mailboxConfigRepository.save(m));
    }

    @Transactional
    public MailboxDto update(UUID id, UpsertMailboxDto dto) {
        MailboxConfig m = find(id);
        // la password salvata vale per il server per cui è stata scritta: riusarla su un altro (o senza SSL) la consegnerebbe
        // a chiunque possa modificare la casella
        boolean serverChanged = !m.getHost().equalsIgnoreCase(dto.getHost()) || m.getPort() != dto.getPort() || m.isSsl() != dto.isSsl();
        if (serverChanged && (dto.getPassword() == null || dto.getPassword().isBlank())) {
            throw new BadRequestException("Hai cambiato host, porta o SSL: reinserisci la password della casella");
        }
        apply(m, dto);
        return MailboxDto.of(mailboxConfigRepository.save(m));
    }

    @Transactional
    public void remove(UUID id) {
        mailboxConfigRepository.delete(find(id));
    }

    // prova la connessione e basta: non importa niente, non muove lastUid.
    // Chi configura una casella IMAP sbaglia porta o TLS al primo tentativo, sempre
    // Questo è metà dell'usabilità della pagina
    public String test(UUID id) {
        MailboxConfig m = find(id);
        try (Store store = imapConnector.open(m, Duration.ofSeconds(10))) {
            Folder f = store.getFolder(m.getFolder());
            f.open(Folder.READ_ONLY);
            int count = f.getMessageCount();
            f.close(false);
            return "OK: " + count + " messaggi in " + m.getFolder();
        } catch (Exception e) {
            log.warn("Prova di connessione fallita per la casella {}", m.getLabel(), e);
            throw new BadRequestException(ImapConnector.describe(e));
        }
    }

    // scansione a mano, per il collaudo. Prende lo stesso lock dello scheduler: senza, i due giri
    // leggono lo stesso lastUid e la stessa mail diventa due ticket (o due note). Niente
    // @Transactional: il lock va committato subito, se no lo scheduler non lo vede, e un messaggio
    // che fallisce segnerebbe rollback-only tutta la scansione
    public void scanNow(UUID id) {
        find(id); // 404 se non esiste, prima di confonderlo con "già in corso"
        if (!outboundGate.open()) throw new ApiException(HttpStatus.BAD_REQUEST, "OUTBOUND_CLOSED");
        MailboxConfig m = mailScannerService.acquire(id).orElseThrow(() ->
                new BadRequestException("Scansione già in corso su questa casella, riprova fra poco"));
        try {
            mailScannerService.scan(m);
            m.setLastError(null);
        } catch (Exception e) {
            log.warn("Mailbox scan failed for {}", m.getLabel(), e);
            m.setLastError(ImapConnector.describe(e));
            throw new BadRequestException(m.getLastError());
        } finally {
            mailScannerService.release(m);
        }
    }

    private MailboxConfig find(UUID id) {
        return mailboxConfigRepository.findById(id).orElseThrow(() -> new NotFoundException("Mailbox not found"));
    }

    private void apply(MailboxConfig m, UpsertMailboxDto dto) {
        // un altro utente o un'altra cartella sono un'altra casella: la posizione di prima lì non vale. L'host no: lo si cambia
        // anche per la stessa casella, e se è un'altra lo dice uidValidity
        if (!Objects.equals(m.getUsername(), dto.getUsername()) || !Objects.equals(m.getFolder(), dto.getFolder())) {
            m.setLastUid(0);
            m.setUidValidity(null);
            m.setLastScanAt(null);
        }
        m.setLabel(dto.getLabel());
        m.setHost(dto.getHost());
        m.setPort(dto.getPort());
        m.setSsl(dto.isSsl());
        m.setUsername(dto.getUsername());
        m.setFolder(dto.getFolder());
        m.setTargetObjectKey(dto.getTargetObjectKey());
        m.setDefaultOwnerId(dto.getDefaultOwnerId());
        m.setActive(dto.isActive());
        // password vuota in update = non la cambiare: la UI non la rimanda
        if (dto.getPassword() != null && !dto.getPassword().isBlank()) {
            m.setPasswordEnc(secretCipher.encrypt(dto.getPassword()));
        }

    }
}
