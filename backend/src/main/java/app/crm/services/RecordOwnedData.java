package app.crm.services;

import java.util.Optional;
import java.util.UUID;

// le righe di un'altra tabella che portano l'id di un record. Chi aggiunge una tabella così registra il suo bean: lo chiamano
// RecordPurgeService e MergeService, dentro la loro transazione
public interface RecordOwnedData {

    // il motivo (in messages/) per cui il record non si può eliminare per sempre
    default Optional<String> refusePurge(UUID recordId) {
        return Optional.empty();
    }

    void purge(UUID recordId);

    // il perdente sta per finire nel cestino: quello che era suo passa al vincitore
    void merge(UUID winnerId, UUID loserId);
}
