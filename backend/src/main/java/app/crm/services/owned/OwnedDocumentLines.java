package app.crm.services.owned;

import app.crm.services.RecordOwnedData;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class OwnedDocumentLines implements RecordOwnedData {

    private final JdbcTemplate jdbc;

    @Override
    public Optional<String> refusePurge(UUID recordId) {
        // l'articolo o l'aliquota di una riga: il documento resterebbe senza
        boolean used = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from document_line where product_id = ? or vat_rate_id = ?)", Boolean.class, recordId, recordId));
        return used ? Optional.of("RECORD_IN_DOCUMENTS") : Optional.empty();
    }

    @Override
    public void purge(UUID recordId) {
        jdbc.update("delete from document_line where document_id = ?", recordId);
    }

    @Override
    public void merge(UUID winnerId, UUID loserId) {
        // le righe di un documento sono il documento: sommarle a quelle di un altro ne cambierebbe il totale
        jdbc.update("update document_line set product_id = ? where product_id = ?", winnerId, loserId);
        jdbc.update("update document_line set vat_rate_id = ? where vat_rate_id = ?", winnerId, loserId);
    }
}
