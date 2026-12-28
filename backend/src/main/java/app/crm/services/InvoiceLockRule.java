package app.crm.services;

import app.crm.entities.EInvoiceStatus;
import app.crm.entities.Record;
import app.crm.repositories.EInvoiceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// la fattura trasmessa allo SDI si corregge solo con una nota di credito. Incasso e scadenza però vanno avanti: li scrive il
// programma
@Component
@RequiredArgsConstructor
class InvoiceLockRule implements DocumentLockRule {

    private static final Lock TRANSMITTED = new Lock("INVOICE_LOCKED", Set.of("notes", "ownerId"), Set.of("status", "dueDate"));

    private final EInvoiceRepository eInvoiceRepository;

    @Override
    public boolean supports(String objectKey) {
        return "invoice".equals(objectKey);
    }

    @Override
    public Optional<Lock> lock(Record record) {
        return Optional.ofNullable(locks(List.of(record)).get(record.getId()));
    }

    @Override
    public Map<UUID, Lock> locks(Collection<Record> records) {
        Map<UUID, Lock> locks = new HashMap<>();
        eInvoiceRepository.findInvoiceIdsByStatusIn(records.stream().map(Record::getId).toList(), EInvoiceStatus.LOCKING)
                .forEach(id -> locks.put(id, TRANSMITTED));
        return locks;
    }
}
