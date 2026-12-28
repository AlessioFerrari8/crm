package app.crm.services;

import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.repositories.EInvoiceRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentLockGuardTest {

    private final EInvoiceRepository eInvoices = mock(EInvoiceRepository.class);
    private final DocumentLockGuard guard = new DocumentLockGuard(List.of(new InvoiceLockRule(eInvoices), new QuoteLockRule()));

    private static Record record(String type, String status, Map<String, Object> data) {
        ObjectType objectType = new ObjectType();
        objectType.setKey(type);
        Record r = new Record();
        r.setId(UUID.randomUUID());
        r.setObjectType(objectType);
        r.setStatus(status);
        r.setData(data);
        return r;
    }

    private void refused(String code, Record r, Set<String> keys, WriteOrigin origin) {
        assertEquals(code, assertThrows(ApiException.class, () -> guard.assertEditable(r, keys, origin)).getCode());
    }

    @Test
    void aTransmittedInvoiceKeepsNotesFreeAndLetsTheSystemMoveStatusAndDueDate() {
        Record invoice = record("invoice", "sent", Map.of());
        when(eInvoices.findInvoiceIdsByStatusIn(any(), any())).thenReturn(List.of(invoice.getId()));

        assertDoesNotThrow(() -> guard.assertEditable(invoice, Set.of("notes", "ownerId"), WriteOrigin.USER));
        assertDoesNotThrow(() -> guard.assertEditable(invoice, Set.of("status", "dueDate", "notes"), WriteOrigin.SYSTEM));
        // "Fatture scadute" è un'automazione
        assertDoesNotThrow(() -> guard.assertEditable(invoice, Set.of("status"), WriteOrigin.WORKFLOW));
        refused("INVOICE_LOCKED", invoice, Set.of("total"), WriteOrigin.WORKFLOW);
        refused("INVOICE_LOCKED", invoice, Set.of("status"), WriteOrigin.PORTAL);
        refused("INVOICE_LOCKED", invoice, Set.of("status"), WriteOrigin.USER);
        refused("INVOICE_LOCKED", invoice, Set.of("notes", "total"), WriteOrigin.USER);
        refused("INVOICE_LOCKED", invoice, Set.of("total"), WriteOrigin.SYSTEM);
        assertThrows(ApiException.class, () -> guard.assertUnlocked(invoice));
    }

    @Test
    void anAcceptedOrSupersededQuoteKeepsOnlyNotesAndOwner() {
        Record accepted = record("quote", "accepted", Map.of("acceptedAt", "2026-01-01T10:00:00Z"));
        Record superseded = record("quote", "superseded", Map.of("acceptedAt", "2026-01-01T10:00:00Z"));
        for (Record quote : List.of(accepted, superseded)) {
            String code = quote == accepted ? "QUOTE_ACCEPTED" : "QUOTE_SUPERSEDED";
            assertDoesNotThrow(() -> guard.assertEditable(quote, Set.of("notes", "ownerId"), WriteOrigin.API));
            refused(code, quote, Set.of("status"), WriteOrigin.USER);
            refused(code, quote, Set.of("validUntil"), WriteOrigin.SYSTEM);
            assertThrows(ApiException.class, () -> guard.assertUnlocked(quote));
        }
        assertDoesNotThrow(() -> guard.assertEditable(accepted, Set.of("status"), WriteOrigin.SYSTEM));
        refused("QUOTE_SUPERSEDED", superseded, Set.of("status"), WriteOrigin.WORKFLOW);
        assertDoesNotThrow(() -> guard.assertUnlocked(record("quote", "sent", Map.of())));
    }

    @Test
    void manyInvoicesAreCheckedWithOneQuery() {
        List<Record> invoices = List.of(record("invoice", null, Map.of()), record("invoice", null, Map.of()));
        when(eInvoices.findInvoiceIdsByStatusIn(any(), any())).thenReturn(List.of(invoices.get(1).getId()));
        assertEquals(Set.of(invoices.get(1).getId()), guard.locks(invoices).keySet());
        verify(eInvoices, times(1)).findInvoiceIdsByStatusIn(any(), any());
    }
}
