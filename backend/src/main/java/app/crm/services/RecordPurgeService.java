package app.crm.services;


import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.NotFoundException;
import app.crm.exceptions.RbacDeniedException;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.PermAction;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

// cancellazione definitiva dal cestino. Prima le righe delle altre tabelle (RecordOwnedData): alcune hanno una chiave esterna
// verso record, e la DELETE fallirebbe
@Service
@RequiredArgsConstructor
public class RecordPurgeService {

    private final RecordRepository recordRepository;
    private final RecordsService recordsService;
    private final RecordAccessService recordAccess;
    private final List<RecordOwnedData> owned;
    private final AuditService auditService;

    @Transactional
    public void purge(Actor actor, String key, UUID id, String ip) {
        // stessi permessi e scope della cancellazione normale. trash() da solo non basta: chiede READ, e chi può leggere il
        // cestino non per questo può distruggere i record
        PermScope scope = recordAccess.authorize(actor, key, PermAction.WRITE);
        Record r = recordsService.trash(actor, key).stream().filter(x -> x.getId().equals(id)).findFirst()
                .orElseThrow(() -> new NotFoundException("Record non nel cestino"));
        if (!RecordAccessService.inScope(actor, scope, r)) throw new RbacDeniedException("Puoi eliminare solo i tuoi record");
        for (RecordOwnedData data : owned) {
            data.refusePurge(id).ifPresent(code -> { throw new ApiException(HttpStatus.BAD_REQUEST, code); });
        }

        owned.forEach(data -> data.purge(id));
        recordRepository.delete(r);
        auditService.log(actor, "purge", key, id.toString(), null, ip);
    }
}
