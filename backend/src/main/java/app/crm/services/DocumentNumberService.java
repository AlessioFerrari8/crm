package app.crm.services;


// Genera i numeri documento. Formati prodotti:
// prefisso "" + anno + padding 0 -> "2025-47" (preventivi, ordini)
// prefisso "TT" niente anno -> "TT643" (ticket)
// prefisso "FT" + anno + padding 4 -> "FT2025-0001" (fatture)
import app.crm.dtos.NumberingView;
import app.crm.dtos.ObjectTypeView;
import app.crm.entities.DocumentSequence;
import app.crm.entities.ObjectType;
import app.crm.exceptions.ApiException;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.DocumentSequenceRepository;
import app.crm.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentNumberService {

    private static final int MAX_NUMBER = 999_999;

    private final DocumentSequenceRepository documentSequenceRepository;
    private final AuditService auditService;
    private final RequestLanguage language;

    // REQUIRES_NEW: il contatore dev'essere immune al rollback di chi lo chiama, altrimenti due
    // creazioni simultanee prendono lo stesso numero. Il prezzo e' che il numero si consuma anche
    // se la create() fallisce dopo, cioe' la numerazione puo' avere dei BUCHI.
    // NON "CORREGGERE" QUESTO, e' voluto: su preventivi, ordini e DDT i buchi sono ammessi.
    // Le FATTURE no - il fisco le vuole senza buchi - ma la soluzione non e' togliere
    // REQUIRES_NEW: e' assegnare il numero al momento dell'EMISSIONE (quando la fattura diventa
    // immutabile) e dentro quella stessa transazione. Lo fara' la fatturazione elettronica.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String next(ObjectType objectType) {
        if (objectType.getNumberingField() == null) return null;

        int year = currentYear(objectType);

        DocumentSequence seq = locked(objectType.getKey(), year);
        seq.setCounter(firstFree(objectType, year, seq.getCounter() + 1));
        seq.setLastIssued(seq.getCounter());
        documentSequenceRepository.save(seq);

        return format(objectType, year, seq.getCounter());
    }

    // variante senza buchi, per le fatture. MANDATORY: dee girare dentro la transazione di chi crea il record,
    // così il lock sulla riga del contatore resta fino al commit e un rollback riporta indietro anche il numero.
    // Il prezzo: due fatture create insieme si mettono in fila
    @Transactional(propagation = Propagation.MANDATORY)
    public String nextGapless(ObjectType objectType) {
        return next(objectType);
    }

    public NumberingView view(ObjectType type) {
        int year = currentYear(type);
        DocumentSequence seq = documentSequenceRepository.findOneByObjectKeyAndYear(type.getKey(), year).orElse(null);
        return view(type, year, lastUsed(type, year, seq),
                firstFree(type, year, seq == null ? 1 : seq.getCounter() + 1));
    }

    // il prossimo numero, per chi quest'anno ha già emesso documenti con un altro programma. Il contatore si può anche
    // riportare indietro, se il numero scritto era sbagliato, ma mai su uno già usato qui
    @Transactional
    public NumberingView startFrom(Actor actor, ObjectType type, long next, String ip) {
        if (next < 1 || next > MAX_NUMBER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NUMBERING_RANGE", Map.of("max", MAX_NUMBER));
        }
        int year = currentYear(type);
        DocumentSequence seq = locked(type.getKey(), year);
        long lastUsed = lastUsed(type, year, seq);
        if (next <= lastUsed) {
            throw new ApiException(HttpStatus.CONFLICT, "NUMBERING_USED",
                    Map.of("last", lastUsed, "document", format(type, year, lastUsed)));
        }
        long before = seq.getCounter() + 1;
        if (next != before) {
            seq.setLastIssued(lastUsed);
            seq.setCounter(next - 1);
            documentSequenceRepository.save(seq);
            auditService.log(actor, "update", "numbering", type.getKey(), Map.of("year", year, "from", before, "to", next), ip);
        }
        return view(type, year, lastUsed, next);
    }

    private NumberingView view(ObjectType type, int year, long lastUsed, long next) {
        return new NumberingView(type.getKey(), ObjectTypeView.pluralLabel(type, language.current()),
                year == 0 ? null : year, lastUsed == 0 ? null : lastUsed, next, format(type, year, next));
    }

    // l'ultimo dato dal programma o scritto a mano in un documento, cestino compreso
    private long lastUsed(ObjectType type, int year, DocumentSequence seq) {
        long issued = seq == null ? 0 : seq.getLastIssued() == null ? seq.getCounter() : seq.getLastIssued();
        return Math.max(issued, documentSequenceRepository.highestWritten(type.getId(), type.getNumberingField(),
                prefix(type, year), prefix(type, year).length() + 1));
    }

    // un numero scritto a mano prima del suo turno non si dà una seconda volta
    private long firstFree(ObjectType type, int year, long from) {
        String prefix = prefix(type, year);
        long free = from;
        for (long written : documentSequenceRepository.writtenFrom(type.getId(), type.getNumberingField(), prefix,
                prefix.length() + 1, from)) {
            if (written > free) break;
            if (written == free) free++;
        }
        return free;
    }

    private static int currentYear(ObjectType type) {
        return type.isNumberingUseYear() ? LocalDate.now().getYear() : 0;
    }

    // la riga nasce prima di bloccarla: due documenti insieme, i primi dell'anno, si mettono in fila anche loro
    private DocumentSequence locked(String key, int year) {
        return documentSequenceRepository.findByObjectKeyAndYear(key, year).orElseGet(() -> {
            documentSequenceRepository.insertIfMissing(UUID.randomUUID(), key, year);
            return documentSequenceRepository.findByObjectKeyAndYear(key, year).orElseThrow();
        });
    }

    private static String prefix(ObjectType type, int year) {
        String prefix = type.getNumberingPrefix() == null ? "" : type.getNumberingPrefix();
        return year > 0 ? prefix + year + type.getNumberingSeparator() : prefix;
    }

    private String format(ObjectType type, int year, long counter) {
        String number = type.getNumberingPadding() > 0
                ? String.format("%0" + type.getNumberingPadding() + "d", counter)
                : String.valueOf(counter);

        return prefix(type, year) + number;
    }
}
