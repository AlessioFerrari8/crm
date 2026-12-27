package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// l'importo scritto a mano sulla fattura esce di scena (campo nascosto), conta il totale: dove le righe non c'erano, e il
// totale quindi manca, ci va quell'importo
@Component
public class FillInvoiceTotal implements DataMigration {

    @Override
    public String key() {
        return "fill-invoice-total";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 100;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.execute("""
                UPDATE record r SET data = jsonb_set(r.data, '{total}', r.data -> 'amount')
                FROM object_type t
                WHERE t.id = r.object_type_id AND t.key = 'invoice'
                  AND coalesce(r.data ->> 'amount', '') <> '' AND coalesce(r.data ->> 'total', '') = ''
                """);
    }
}
