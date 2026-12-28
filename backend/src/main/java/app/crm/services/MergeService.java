package app.crm.services;

import app.crm.entities.FieldDef;
import app.crm.entities.Record;
import app.crm.exceptions.BadRequestException;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.PermAction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// Fusione di due record dello stesso tipo. Il perdente non viene cancellato, ma viene
// messo nel cestino (isDeleted): un merge sbagliato deve essere recuperabile, e il
// cestino esiste già per questo

@Service
@RequiredArgsConstructor
public class MergeService {

    private final RecordRepository recordRepository;
    private final RecordWriter recordWriter;
    private final List<RecordOwnedData> owned;
    private final RecordAccessService recordAccess;
    private final DocumentLockGuard documentLockGuard;
    private final AuditService auditService;

    // winnerId sopravvive, loserId finisce nel cestino
    // fieldsFromLoser: le chiavi che l'utente ha scelto di rpendere dal perdente
    // nella UI di confronto affiancato (colonna sinistra / colonna destra)
    @Transactional
    public Record merge(Actor actor, UUID winnerId, UUID loserId, List<String> fieldsFromLoser) {
        if (winnerId.equals(loserId)) {
            throw new BadRequestException("Cannot merge a record with itself");
        }

        // le due righe si bloccano sempre nello stesso ordine: "A dentro B" e "B dentro A" insieme le cestinerebbero entrambe
        recordRepository.lockAll(List.of(winnerId, loserId));
        Record winner = load(actor, winnerId);
        Record loser = load(actor, loserId);
        // il perdente finisce nel cestino: serve poterlo eliminare
        String key = loser.getObjectType().getKey();
        recordAccess.assertRemovable(actor, recordAccess.authorize(actor, key, PermAction.WRITE), loser);

        if (!winner.getObjectType().getId().equals(loser.getObjectType().getId())) {
            throw new BadRequestException("Records of different types cannot be merged");
        }

        // 1. chi citava il perdente nei suoi dati ora cita il vincitore, altrimenti resterebbe appeso a un record nel cestino
        recordWriter.replaceReferences(actor, loserId, winnerId, null);

        // 2. note, etichette, collegamenti, allegati, ore: restando sul perdente sparirebbero dalla scheda, e svuotando il
        // cestino si cancellerebbero
        owned.forEach(data -> data.merge(winnerId, loserId));

        // 3. il perdente nel cestino, prima del vincitore: un campo unico preso da lui risulterebbe già usato. Unire non è
        // eliminare né modificare: le automazioni su quegli eventi non partono
        WriteOptions quiet = new WriteOptions(null, null, null, null, WriteOrigin.SYSTEM, false);
        recordWriter.delete(actor, loser, quiet);

        // 4. i campi scelti: solo quelli che il tipo dichiara e che si possono scrivere a mano
        Map<String, Object> loserData = loser.getData() != null ? loser.getData() : Map.of();
        Set<String> writable = winner.getObjectType().getFields().stream()
                .filter(f -> !f.isReadonly()).map(FieldDef::getKey).collect(Collectors.toSet());
        Map<String, Object> chosen = new LinkedHashMap<>();
        for (String field : fieldsFromLoser == null ? List.<String>of() : fieldsFromLoser) {
            if (writable.contains(field) && loserData.containsKey(field)) chosen.put(field, loserData.get(field));
        }
        recordWriter.update(actor, winner, chosen, quiet);

        auditService.log(actor, "merge", winner.getObjectType().getKey(),
                winnerId.toString(), Map.of("loser", loserId.toString()), null);

        return winner;
    }

    // unire vuol dire modificare il vincitore e cestinare il perdente: su entrambi valgono almeno le regole di una modifica
    private Record load(Actor actor, UUID id) {
        Record record = recordAccess.assertWritable(actor, id);
        documentLockGuard.assertUnlocked(record);
        return record;
    }
}
