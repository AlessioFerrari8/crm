package app.crm.services;

import app.crm.entities.Record;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

// il preventivo superato da una revisione, e quello accettato: il pdf che il cliente ha in mano e quello nel CRM devono dire la
// stessa cosa
@Component
class QuoteLockRule implements DocumentLockRule {

    private static final Set<String> FREE = Set.of("notes", "ownerId");
    // nemmeno lo stato: riaperto, si potrebbero accettare tutte e due le versioni
    private static final Lock SUPERSEDED = new Lock("QUOTE_SUPERSEDED", FREE, Set.of());
    private static final Lock ACCEPTED = new Lock("QUOTE_ACCEPTED", FREE, Set.of("status"));

    @Override
    public boolean supports(String objectKey) {
        return "quote".equals(objectKey);
    }

    @Override
    public Optional<Lock> lock(Record quote) {
        if (DocumentLockGuard.SUPERSEDED.equals(quote.getStatus())) return Optional.of(SUPERSEDED);
        boolean accepted = quote.getData() != null && quote.getData().get("acceptedAt") != null;
        return accepted ? Optional.of(ACCEPTED) : Optional.empty();
    }
}
