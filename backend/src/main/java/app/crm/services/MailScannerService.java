package app.crm.services;

import app.crm.config.StartupGate;
import app.crm.entities.MailboxConfig;
import app.crm.modules.ModuleService;
import app.crm.repositories.MailboxConfigRepository;
import jakarta.mail.Folder;
import jakarta.mail.FolderClosedException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Store;
import jakarta.mail.StoreClosedException;
import jakarta.mail.UIDFolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class MailScannerService {
    private final MailboxConfigRepository mailboxConfigRepository;
    private final MailMessageImporter mailMessageImporter;
    private final ImapConnector imapConnector;
    private final StartupGate startupGate;
    private final OutboundGate outboundGate;
    private final TaskExecutor mailTaskExecutor;
    private final ModuleService moduleService;

    // le caselle in coda o in lettura: con un server lento i giri si accumulerebbero uno dietro l'altro
    private final Set<UUID> queued = ConcurrentHashMap.newKeySet();

    // il lock dura 5 minuti: più del giro più lungo plausibile, ma sempre meno dell'intervallo tra
    // due giri consecutivi bloccati
    private static final Duration LOCK = Duration.ofMinutes(5);

    // qui si mettono solo in coda: le legge mailTaskExecutor
    // @EnableScheduling è già attivo (lo usa WorkflowScheduler)
    @Scheduled(fixedDelayString = "${app.mailscanner.delay-ms:120000}")
    public void scanAll() {
        if (!startupGate.isReady() || !outboundGate.open() || !moduleService.isEnabled("channel_email")) return;
        for (MailboxConfig listed : mailboxConfigRepository.findByActiveTrue()) {
            UUID id = listed.getId();
            if (!queued.add(id)) continue;
            try {
                mailTaskExecutor.execute(() -> {
                    try {
                        scanOne(id);
                    } finally {
                        queued.remove(id);
                    }
                });
            } catch (TaskRejectedException e) {
                queued.remove(id);
                log.warn("Mail queue is full, mailbox {} waits for the next round", listed.getLabel());
            }
        }
    }

    private void scanOne(UUID id) {
        Optional<MailboxConfig> locked = acquire(id);
        if (locked.isEmpty()) return; // qualcun altro sta girando
        MailboxConfig box = locked.get();
        try {
            scan(box);
            box.setLastError(null);
        } catch (Exception e) {
            log.warn("Mailbox scan failed for {}", box.getLabel(), e);
            box.setLastError(ImapConnector.describe(e));
        } finally {
            release(box);
        }
    }

    // il lock sta sulla riga, non sull'oggetto in memoria: l'elenco di scanAll è caricato a inizio giro
    // e quando si arriva a una casella può essere vecchia di minuti (nel frattempo "Scarica ora" può
    // averla già scansionata). Dopo il lock la casella si rilegge, così lastUid è quello vero e a fine
    // giro non torna indietro: altrimenti la stessa mail diventa due ticket
    Optional<MailboxConfig> acquire(UUID id) {
        Instant now = Instant.now();
        if (mailboxConfigRepository.tryLock(id, now, now.plus(LOCK)) == 0) {
            return Optional.empty();
        }
        return mailboxConfigRepository.findById(id);
    }


    void release(MailboxConfig box) {
        mailboxConfigRepository.savePosition(box, null);
        mailboxConfigRepository.saveOutcome(box, Instant.now());
        mailboxConfigRepository.unlock(box.getId());
    }

    void scan(MailboxConfig box) throws MessagingException {
        try (Store store = imapConnector.open(box, Duration.ofSeconds(30))) {
            Folder folder = store.getFolder(box.getFolder());
            folder.open(Folder.READ_ONLY);        // vedi la nota sotto
            UIDFolder uf = (UIDFolder) folder;

            // casella appena collegata, o UID rinumerati dal server: si parte dalla fine della cartella. Partire da 0 farebbe
            // un ticket di ogni messaggio ricevuto negli anni
            long uidValidity = uf.getUIDValidity();
            if (box.getUidValidity() == null ? !hasWorked(box) : box.getUidValidity() != uidValidity) {
                int count = folder.getMessageCount();
                box.setLastUid(count == 0 ? 0 : uf.getUID(folder.getMessage(count)));
                log.info("Mailbox {} starts from uid {}", box.getLabel(), box.getLastUid());
            }
            box.setUidValidity(uidValidity);

            // getMessagesByUID è inclusivo su entrambi gli estremi: si parte
            // da last+1, o si rilegge l'ultimo messaggio a ogni giro
            Message[] msgs = uf.getMessagesByUID(box.getLastUid() + 1,
                    UIDFolder.LASTUID);
            for (Message m : msgs) {
                long uid = uf.getUID(m);
                if (uid <= box.getLastUid()) continue;
                try {
                    mailMessageImporter.importMessage(box, m);
                } catch (FolderClosedException | StoreClosedException e) {
                    throw e; // è caduta la connessione, il messaggio è buono: il prossimo giro riparte da lui
                } catch (Exception e) {
                    // un messaggio malformato non deve bloccare la coda per
                    // sempre: si logga, si va avanti, l'UID avanza comunque
                    log.warn("Cannot import message uid={}", uid, e);
                }
                // subito e nel database, non a fine giro: se poi la connessione cade o il server si riavvia, i messaggi già
                // importati non tornano. Il lock si allunga, perché un arretrato può durare più di LOCK
                box.setLastUid(uid);
                if (mailboxConfigRepository.savePosition(box, Instant.now().plus(LOCK)) == 0) {
                    log.info("Mailbox {} changed during the scan, stopping", box.getLabel());
                    break;
                }
            }
            folder.close(false);
        }
    }

    // solo per le righe senza uidValidity. Con lastUid 0 decide l'ultima scansione: se è riuscita la cartella era vuota, e
    // quello che c'è adesso è posta nuova
    private static boolean hasWorked(MailboxConfig box) {
        return box.getLastUid() > 0 || (box.getLastScanAt() != null && box.getLastError() == null);
    }
}
