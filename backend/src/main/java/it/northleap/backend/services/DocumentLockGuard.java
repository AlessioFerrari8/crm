package it.northleap.backend.services;


import it.northleap.backend.entities.EInvoiceStatus;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.repositories.EInvoiceRepository;
import it.northleap.backend.repositories.RecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

// i documenti che non si toccano più: la fattura trasmessa allo SDI, il preventivo accettato dal cliente e quello superato
// da una revisione. Si blocca nel service, non nella UI: l'API ed anche i workflow passano di qui senza guardare i bottoni
@Component
@RequiredArgsConstructor
public class DocumentLockGuard {

    // stato di un preventivo da cui è nata una revisione
    static final String SUPERSEDED = "superseded";

    private final EInvoiceRepository eInvoiceRepository;
    private final RecordRepository recordRepository;

    public void assertEditable(String objectKey, UUID recordId) {
        if ("invoice".equals(objectKey) && eInvoiceRepository.existsByInvoice_IdAndStatusIn(recordId, EInvoiceStatus.LOCKING)) {
            throw new BadRequestException("Fattura già trasmessa allo SDI: per correggerla emetti una nota di credito", "INVOICE_LOCKED");
        }
        if ("quote".equals(objectKey)) recordRepository.findByIdAndIsDeletedFalse(recordId).ifPresent(quote -> {
            if (SUPERSEDED.equals(quote.getStatus())) {
                throw new BadRequestException("Preventivo superato da una revisione: modifica quella", "QUOTE_SUPERSEDED");
            }
            if (quote.getData() != null && quote.getData().get("acceptedAt") != null) {
                // il pdf che il cliente ha in mano e quello nel CRM devono dire la stessa cosa
                throw new BadRequestException("Preventivo già accettato dal cliente: fai una nuova revisione", "QUOTE_ACCEPTED");
            }
        });
    }
}
