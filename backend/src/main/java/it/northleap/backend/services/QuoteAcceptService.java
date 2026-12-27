package it.northleap.backend.services;

import it.northleap.backend.entities.Record;
import it.northleap.backend.events.RecordUpdatedEvent;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.repositories.DocumentLineRepository;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// il preventivo che il cliente accetta da un link. Nessuna tabella: quattro campi sul preventivo (acceptToken,
// sentAt, acceptedAt, acceptNote). Il lato pubblico carica il record per token e non passa mai da RecordsService
// Lì serve un Actor, e inventarne uno "di sistema" con scope ALL vorrebbe dire una porta che legge qualuque record
// del CRM
@Service
@RequiredArgsConstructor
public class QuoteAcceptService {

    private final RecordsService recordsService;
    private final RecordRepository recordRepository;
    private final DocumentLineRepository documentLineRepository;
    private final DocumentTotalService documentTotalService;
    private final PdfService pdfService;
    private final DocumentLockGuard documentLockGuard;
    private final RecordAccessService recordAccess;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;

    @Value("${app.quote.accept-secret}")
    private String secret;

    @Value("${app.frontend.base-url}")
    private String frontendBaseUrl;

    // quello che nasce mandando il preventivo e con la risposta del cliente: appartiene a questa versione e a nessun'altra
    static boolean belongsToAcceptance(String fieldKey) {
        return fieldKey.equals("sentAt") || fieldKey.startsWith("accept");
    }

    // l'unica risposta alla domanda "si può accettare?": la usano il link pubblico e il portale
    public static boolean acceptable(Record quote) {
        return "sent".equals(quote.getStatus()) && data(quote).get("acceptedAt") == null && !expired(quote);
    }

    private static boolean expired(Record quote) {
        LocalDate validUntil = validUntil(quote);
        return validUntil != null && validUntil.isBefore(LocalDate.now());
    }

    // null = nessuna scadenza. Un dato importato può non essere una data: non deve fermare il cliente con un errore
    private static LocalDate validUntil(Record quote) {
        String raw = String.valueOf(data(quote).get("validUntil"));
        try {
            return LocalDate.parse(raw.length() > 10 ? raw.substring(0, 10) : raw);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    // un preventivo mai compilato ha data null
    private static Map<String, Object> data(Record quote) {
        return quote.getData() != null ? quote.getData() : Map.of();
    }

    public record PublicQuote(String number, String customer, String total, String validUntil, boolean accepted) { }

    // lato interno: genera (o rigenera, revocando il vecchio) il link da mandare al cliente
    @Transactional
    public String createLink(Actor actor, UUID quoteId) {
        Record quote = recordsService.findOne(actor, "quote", quoteId).record();
        recordAccess.assertWritable(actor, quoteId);
        documentLockGuard.assertEditable("quote", quoteId);
        String token = CampaignService.randomToken();
        Map<String, Object> data = new LinkedHashMap<>(data(quote));
        data.put("acceptToken", token);
        data.put("sentAt", Instant.now().toString());
        quote.setData(data);
        // si accetta solo un preventivo inviato: rimandarne uno rifiutato lo riapre
        if (!"accepted".equals(quote.getStatus())) RecordStatus.write(quote, "sent");
        auditService.log(actor, "quote.link", "quote", quoteId.toString(), null, null);
        return frontendBaseUrl + "/q/" + quoteId + "?t=" + token + "&s=" + sign(quoteId, token);
    }

    @Transactional(readOnly = true)
    public PublicQuote view(UUID id, String token, String sig) {
        Record q = load(id, token, sig);
        var totals = documentTotalService.compute(q, documentLineRepository.findByDocumentIdOrderByLineNo(id));
        LocalDate valid = validUntil(q);
        return new PublicQuote(str(q.getData().get("number")), customerName(q), totals.total().toPlainString(),
                valid == null ? null : valid.toString(), q.getData().get("acceptedAt") != null);
    }

    @Transactional(readOnly = true)
    public PdfService.Rendered pdf(UUID id, String token, String sig) {
        return pdfService.printPublic(load(id, token, sig));
    }

    // un click, timestamp, IP. Poi partono i workflow che esistono già (conversione in ordine, notifiche)
    @Transactional
    public void accept(UUID id, String token, String sig, String note, String ip) {
        accept(load(id, token, sig), note, ip);
    }

    // stessa accettazione dal portale clienti: lì l'appartenenza l'ha già verificata PortalAccessService.assertOwned, qui
    // non si ricontrolla
    @Transactional
    public void accept(Record q, String note, String ip) {
        if (data(q).get("acceptedAt") != null) return; // doppio click: idempotente, non un errore
        // il link vecchio resta nella posta del cliente: non deve accettare un'offerta già sostituita
        if (DocumentLockGuard.SUPERSEDED.equals(q.getStatus())) {
            throw new BadRequestException("Questo preventivo è stato sostituito da una versione più recente", "QUOTE_SUPERSEDED");
        }
        if (expired(q)) throw new BadRequestException("Il preventivo è scaduto: chiedi un'offerta aggiornata");
        if (!acceptable(q)) throw new BadRequestException("Questo preventivo non si può più accettare");
        Map<String, Object> before = data(q);
        String beforeStatus = q.getStatus();
        Map<String, Object> data = new LinkedHashMap<>(before);
        data.put("acceptedAt", Instant.now().toString());
        data.put("acceptIp", ip);
        if (note != null && !note.isBlank()) data.put("acceptNote", note.strip().substring(0, Math.min(note.strip().length(), 1000)));
        data.remove("acceptToken"); // il link ha fatto il suo lavoro
        q.setData(data);
        RecordStatus.write(q, "accepted");
        recordRepository.save(q);
        // lo stesso evento di RecordsService.update: è quello che fa scattare i workflow su field.changed
        events.publishEvent(new RecordUpdatedEvent("quote", q, before, beforeStatus));
    }

    // 404 per tutto: token sbagliato, firma sbagliata, record inesistente. Un 403 confermerebbe che esiste
    private Record load(UUID id, String token, String sig) {
        if (token == null || sig == null) throw new NotFoundException("Link non valido");
        if (!MessageDigest.isEqual(sign(id, token).getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8))) {
            throw new NotFoundException("Link non valido");
        }
        Record q = recordRepository.findByIdAndIsDeletedFalse(id)
                .filter(r -> "quote".equals(r.getObjectType().getKey()))
                .orElseThrow(() -> new NotFoundException("Link non valido"));
        Object current = q.getData() == null ? null : q.getData().get("acceptToken");
        boolean accepted = q.getData() != null && q.getData().get("acceptedAt") != null;
        // dopo l'accettazione il token non c'è più, ma il link deve continuare a mostrare "accettato"
        if (!accepted && (current == null || !MessageDigest.isEqual(current.toString().getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8)))) {
            throw new NotFoundException("Link non valido");
        }
        return q;
    }

    private String sign(UUID id, String token) {
        return HmacUtil.sha256Hex(secret, id + "." + token);
    }

    private String customerName(Record q) {
        for (String key : new String[]{"company", "contact"}) {
            Object v = q.getData().get(key);
            if (v == null || v.toString().isBlank()) continue;
            return recordRepository.findByIdAndIsDeletedFalse(UUID.fromString(v.toString())).map(Record::getTitle).orElse("");
        }
        return "";
    }

    private String str(Object o) { return o == null ? "" : o.toString(); }
}
