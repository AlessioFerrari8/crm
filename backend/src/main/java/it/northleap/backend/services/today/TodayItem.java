package it.northleap.backend.services.today;

import java.math.BigDecimal;
import java.util.UUID;

// Una riga di un blocco. `at` è un istante ISO oppure una data sola (evento di tutto il giorno, scadenze senza ora);
// `status` è lo stato prima della spunta, serve ad annullarla
public record TodayItem(
        UUID id,
        String objectKey,
        String title,
        String subtitle,
        String at,
        BigDecimal amount,
        Customer customer,
        boolean overdue,
        boolean canComplete,
        String status
) {
    public record Customer(UUID id, String objectKey, String title) {
    }
}
