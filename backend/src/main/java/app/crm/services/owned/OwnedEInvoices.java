package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

// un documento fiscale non si distrugge: la legge vuole che resti dieci anni
@Component
@RequiredArgsConstructor
class OwnedEInvoices implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public Optional<String> refusePurge(UUID recordId) {
        boolean fiscal = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from e_invoice where invoice_id = ?)", Boolean.class, recordId));
        return fiscal ? Optional.of("INVOICE_HAS_EINVOICE") : Optional.empty();
    }

    @Override
    public void purge(UUID recordId) {
        // niente da togliere: con una fattura elettronica l'eliminazione è già stata rifiutata
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        // resta alla fattura per cui è stata generata: l'xml porta il suo numero
    }
}
