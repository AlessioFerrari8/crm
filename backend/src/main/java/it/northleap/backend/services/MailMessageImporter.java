package it.northleap.backend.services;

import jakarta.mail.FolderClosedException;
import it.northleap.backend.dtos.UpsertRecordDto;
import it.northleap.backend.entities.MailboxConfig;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.repositories.UserRepository;
import it.northleap.backend.repositories.UserRoleRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.StoreClosedException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.*;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class MailMessageImporter {

    private final RecordsService recordsService;
    private final RecordRepository recordRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final FileStorageService fileStorageService;
    private final NotesService notesService;
    private final RecordQueryService recordQueryService;
    private final ObjectTypeRepository objectTypeRepository;

    // lo stesso tetto dei file caricati dall'interfaccia
    @Value("${spring.servlet.multipart.max-file-size:25MB}")
    private DataSize maxAttachment = DataSize.ofMegabytes(25);

    // un testo si carica per intero prima di poterlo tagliare
    private static final int MAX_TEXT_BYTES = 5_000_000;

    // tutti gli allegati di un messaggio insieme, in volte il limite del singolo
    private static final int MAX_ATTACHMENTS_TOTAL = 4;

    // filename e mime sono varchar(255)
    private static final int MAX_FILENAME = 200;

    // quanti messaggi precedenti si guardano per ritrovare il ticket
    private static final int MAX_REFERENCES = 20;

    // il corpo oltre questa soglia si taglia: una mail con dentro un preventivo incollato
    // dieci volte esiste davvero
    private static final int MAX_BODY = 100_000;

    private static final Pattern MESSAGE_ID = Pattern.compile("<[^<>\\s]+>");

    // il token che le risposte in uscita devono riportare nell'oggetto
    private static final Pattern THREAD = Pattern.compile("\\[#NL-([0-9a-f]{8})]");

    @Transactional
    public void importMessage(MailboxConfig box, Message message) throws Exception {
        if (isAutoReply(message)) {
            // un "fuori sede" che crea un ticket che manda una notifica che genera un "fuori sede": la prima
            // volta sono 400 ticket
            log.info("Skipping auto-reply on mailbox {}", box.getLabel());
            return;
        }

        String subject = message.getSubject() == null ? "(senza oggetto)" : message.getSubject();

        String from = firstAddress(message);
        String body = textOf(message);
        // prima di scrivere qualunque cosa: se cade la connessione il messaggio si rilegge intero, senza ticket a metà
        List<MultipartFile> attachments = attachmentsOf(message);

        // 1: il token nell'oggetto è l'aggancio più affidabile. 2: i messaggi a cui questo risponde
        Matcher m = THREAD.matcher(subject);
        Optional<Record> existing = m.find() ? ticketWith(box, "threadKey", m.group(1)) : Optional.empty();
        if (existing.isEmpty()) existing = repliedTo(box, message);
        if (existing.isPresent()) {
            boolean fromRequester = appendToTicket(box, existing.get(), from, body);
            store(attachments, existing.get().getId(), box.getDefaultOwnerId(), fromRequester);
            return;
        }

        Actor actor = actorOf(box);
        UpsertRecordDto dto = new UpsertRecordDto();
        Map<String, Object> data = new HashMap<>();
        data.put("subject", subject.replaceAll("\\[#NL-[0-9a-f]{8}]", "").trim());
        data.put("description", body);
        data.put("fromEmail", from);
        data.put("receivedAt", message.getSentDate() == null ? Instant.now().toString() : message.getSentDate().toInstant().toString());
        data.put("status", "open");
        // la chiave con cui le risposte torneranno a casa. Va scritta dal primo giorno: se non è negli
        // oggetti di oggi, le risposte di domani non si agganciano a niente
        data.put("threadKey", UUID.randomUUID().toString().substring(0, 8));
        // Il messageId serve al secondo criterio di aggancio (repliedTo)
        data.put("messageId", header(message, "Message-Id"));
        dto.setData(data);
        dto.setOwnerId(box.getDefaultOwnerId());

        Record created = recordsService.createInternal(actor, box.getTargetObjectKey(), dto, "mailscanner");

        store(attachments, created.getId(), box.getDefaultOwnerId(), true);
    }

    // NON creare contatti automaticamente: la prima newsletter di spam che passa ti fonda l'anagrafica
    // Qui si cerca e basta, se non c'è, resta fromEmail dentro data
    private Actor actorOf(MailboxConfig box) {
        UUID ownerId = box.getDefaultOwnerId();
        if (ownerId == null) {
            throw new IllegalStateException("Mailbox " + box.getLabel() + " has no default owner");
        }
        User user = userRepository.findById(ownerId)
                .orElseThrow(() -> new IllegalStateException("Default owner of mailbox " + box.getLabel() + " not found"));
        List<UUID> roleIds = userRoleRepository.findByUser_Id(ownerId).stream()
                .map(ur -> ur.getRole().getId())
                .toList();

        return new Actor(user.getId(), ActorType.USER, user.getEmail(), roleIds);
    }

    // cinque righe di guardia, e la prima volta che servono risparmiano una giornata
    private boolean isAutoReply(Message message) throws Exception {
        String auto = header(message, "Auto-Submitted");
        if (auto != null && !auto.equalsIgnoreCase("no")) return true;
        if (header(message, "X-Autoreply") != null) return true;
        if (header(message, "X-Autorespond") != null) return true;
        String precedence = header(message, "Precedence");
        if (precedence != null && List.of("bulk", "list", "junk")
                .contains(precedence.toLowerCase())) return true;
        String from = firstAddress(message);
        if (from == null) return true;
        String f = from.toLowerCase();

        return f.startsWith("mailer-daemon@") || f.startsWith("postmaster@")
                || f.contains("noreply@") || f.contains("no-reply@");
    }

    private String header(Message message, String name) throws Exception {
        String[] v = message.getHeader(name);
        return (v == null || v.length == 0) ? null : v[0];
    }

    private String firstAddress(Message message) throws Exception {
        var from = message.getFrom();
        if (from == null || from.length == 0) return null;
        return from[0] instanceof InternetAddress ia ? ia.getAddress() : from[0].toString();
    }

    // text/plain se c'è, altrimenti l'HTML ridotto a testo. jsoup arriva già con la fase 5 (build.gradle:65), nessuna
    // dipendeza nuova
    private String textOf(Part part) throws Exception {
        if (part.isMimeType("text/plain")) {
            return truncate(read(part));
        }
        if (part.isMimeType("text/html")) {
            return truncate(Jsoup.parse(read(part)).text());
        }
        if (part.isMimeType("multipart/*") && part.getContent() instanceof Multipart mp) {
            String html = null;
            for (int i = 0; i < mp.getCount(); i++) {
                Part p = mp.getBodyPart(i);
                if (Part.ATTACHMENT.equalsIgnoreCase(p.getDisposition())) continue;
                if (p.isMimeType("text/plain")) {
                    return truncate(read(p));
                }
                if (p.isMimeType("text/html") && html == null) {
                    html = read(p);
                }
                if (p.isMimeType("multipart/*")) {
                    String nested = textOf(p);
                    if (!nested.isBlank()) return nested;
                }
            }
            if (html != null) return truncate(Jsoup.parse(html).text());
        }
        return "";
    }

    private String read(Part part) throws Exception {
        if (part.getSize() > MAX_TEXT_BYTES) return "(testo troppo lungo: si legge nella casella di posta)";
        return String.valueOf(part.getContent());
    }

    private String truncate(String s) {
        return s.length() <= MAX_BODY ? s : s.substring(0, MAX_BODY) + "\n[...]";
    }

    // gli allegati passano da FileStorageService, quindi anche dai controlli su BLOCKED_EXTENSIONS, che è
    // esattamente quello che voglio, così nessuno deve poter mettere un .exe nel CRM mandando una mail
    private void store(List<MultipartFile> attachments, UUID recordId, UUID actorId, boolean customerVisible) {
        for (MultipartFile file : attachments) {
            try {
                fileStorageService.store(file, actorId, recordId, customerVisible);
            } catch (RuntimeException e) {
                // un allegato rifiutato non deve far perdere il ticket
                log.warn("Attachment skipped on record {}: {}", recordId, e.getMessage());
            }
        }
    }

    private List<MultipartFile> attachmentsOf(Message message) throws Exception {
        List<MultipartFile> found = new ArrayList<>();
        if (!message.isMimeType("multipart/*") || !(message.getContent() instanceof Multipart mp)) return found;
        long total = 0;
        for (int i = 0; i < mp.getCount(); i++) {
            Part p = mp.getBodyPart(i);
            try {
                if (!Part.ATTACHMENT.equalsIgnoreCase(p.getDisposition()) || p.getFileName() == null) continue;
                // la dimensione la dice il server ed è quella in base64, più lunga di un terzo e con gli a capo
                if (p.getSize() > maxAttachment.toBytes() * 1.4 || total > maxAttachment.toBytes() * (MAX_ATTACHMENTS_TOTAL - 1)) {
                    log.warn("Attachment skipped: {} bytes, {} already read from the same message", p.getSize(), total);
                    continue;
                }
                try (var in = p.getInputStream()) {
                    byte[] bytes = in.readAllBytes();
                    total += bytes.length;
                    found.add(new InMemoryMultipartFile(filename(p), mime(p), bytes));
                }
            } catch (Exception e) {
                // la connessione caduta arriva dallo stream dentro una IOException: non è colpa dell'allegato
                if (isDisconnected(e)) throw e;
                if (e.getCause() instanceof MessagingException cause && isDisconnected(cause)) throw cause;
                log.warn("Attachment skipped: {}", e.getMessage());
            }
        }
        return found;
    }

    private static boolean isDisconnected(Exception e) {
        return e instanceof FolderClosedException || e instanceof StoreClosedException;
    }

    // si accorcia davanti: in fondo c'è l'estensione
    private static String filename(Part part) throws Exception {
        String name = MimeUtility.decodeText(part.getFileName());
        return name.length() <= MAX_FILENAME ? name : name.substring(name.length() - MAX_FILENAME);
    }

    // senza i parametri: tra quelli c'è di nuovo il nome del file
    private static String mime(Part part) throws Exception {
        String type = part.getContentType();
        type = type == null ? "" : type.split(";", 2)[0].trim();
        return type.isEmpty() || type.length() > 255 ? "application/octet-stream" : type;
    }

    // confronto esatto e solo sul modulo della casella: otto esadecimali sono anche l'inizio di un UUID qualsiasi, e
    // cercandoli in tutti i dati la risposta di un cliente finiva su un record che non c'entra
    private Optional<Record> ticketWith(MailboxConfig box, String field, String value) {
        return objectTypeRepository.findByKey(box.getTargetObjectKey())
                .flatMap(type -> recordQueryService.findIdByFieldValue(type.getId(), field, value))
                .flatMap(recordRepository::findById);
    }

    // chi risponde all'assistenza cita la conversazione intera, quindi anche il messaggio da cui è nato il ticket
    private Optional<Record> repliedTo(MailboxConfig box, Message message) throws Exception {
        String cited = Objects.toString(header(message, "References"), "") + " " + Objects.toString(header(message, "In-Reply-To"), "");
        return MESSAGE_ID.matcher(cited).results().map(MatchResult::group).distinct().limit(MAX_REFERENCES)
                .flatMap(id -> ticketWith(box, "messageId", id).stream()).findFirst();
    }

    // una risposta non è un secondo ticket: è una nota sul primo, e se era chiuso lo riapre
    private boolean appendToTicket(MailboxConfig box, Record ticket, String from, String body) {
        Actor actor = actorOf(box);
        var note = new it.northleap.backend.dtos.CreateNoteDto();

        // createNoteDto.body è @NotBlank @Size(max = 4000), ma @Valid scatta solo nel controller: qui nessuno
        // lo controlla, e NotesService.create fa getBody().trim()
        String text = "Da " + (from == null ? "mittente sconosciuto" : from) + ":\n" + (body.isBlank() ? "(vuoto)" : body);
        note.setBody(text.length() > 4000 ? text.substring(0, 3990) + "\n[...]" : text );
        boolean fromRequester = notesService.createFromMail(actor, ticket, from, note).isCustomerVisible();
        if ("closed".equals(ticket.getStatus())) {
            RecordStatus.write(ticket, "open");
            recordRepository.save(ticket);
        }
        return fromRequester;
    }



}
