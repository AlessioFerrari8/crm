package app.crm.timeline;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Le fatture elettroniche, una voce ciascuna con lo stato di adesso e l'ultima ricevuta. Chi legge la fattura le può leggere
@Component
@RequiredArgsConstructor
class EInvoiceSource implements TimelineSource {

    private static final String AT = "coalesce(e.sent_at, e.created_at)";

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Set<String> kinds() {
        return Set.of("einvoice");
    }

    @Override
    public List<TimelineItem> fetch(TimelineQuery q) {
        return jdbc.query("SELECT e.id, e.invoice_id, " + AT + " AS at, e.filename, lower(e.status) AS status, "
                + "e.notifications->-1->>'message' AS message FROM e_invoice e WHERE e.invoice_id = " + TimelineQuery.ANY_ID
                + q.page(AT, "e.id"), q.params(), (rs, n) -> {
            Map<String, Object> data = new HashMap<>();
            data.put("invoiceId", rs.getObject("invoice_id", UUID.class));
            return new TimelineItem(rs.getObject("id", UUID.class), "einvoice", TimelineQuery.instant(rs, "at"), null, null,
                    rs.getString("filename"), rs.getString("message"), null, null, null, rs.getString("status"),
                    q.origin(rs.getObject("invoice_id", UUID.class)), List.of(), data);
        });
    }
}
