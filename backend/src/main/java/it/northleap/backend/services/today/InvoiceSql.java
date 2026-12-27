package it.northleap.backend.services.today;

// Le fatture ridotte a quello che serve per contare i soldi: una sola definizione per la pagina Oggi, i suoi elenchi e
// i grafici. Vuole i parametri :invoiceType, :zone e, con scope OWN, :invoiceOwner
public final class InvoiceSql {

    private InvoiceSql() {
    }

    // amount è già col segno: la nota di credito (TD04) sottrae
    public static String cte(TodayScope.Scoped invoices) {
        String gross = "coalesce(nullif(" + TodaySql.money("r.data->>'total'") + ", 0), "
                + TodaySql.money("r.data->>'amount'") + ", 0)";
        return "WITH inv AS MATERIALIZED (SELECT r.id, r.title, r.owner_id, coalesce(r.status, '') AS status, "
                + "coalesce(r.data->>'documentType', '') = 'TD04' AS credit, "
                + "CASE WHEN r.data->>'documentType' = 'TD04' THEN -abs(" + gross + ") ELSE " + gross + " END AS amount, "
                + TodaySql.day("r.data->>'dueDate'") + " AS due, "
                + TodaySql.day("r.data->>'issueDate'") + " AS issued, "
                + "r.data->>'number' AS number, r.data->>'originalInvoice' AS original, "
                + "r.data->>'company' AS company, r.data->>'contact' AS contact "
                + "FROM record r WHERE r.object_type_id = :invoiceType AND r.is_deleted = false AND "
                + invoices.condition("r", "invoiceOwner") + ") ";
    }

    // da incassare: tutto quello che non è né bozza né pagato
    public static final String OPEN = "i.status NOT IN ('draft', 'paid')";

    // una nota di credito senza scadenza sua scala lo scaduto quando lo è la fattura che rettifica
    public static final String OVERDUE = OPEN + " AND (coalesce(i.due < :today, false) OR "
            + "(i.credit AND o.status NOT IN ('draft', 'paid') AND coalesce(o.due < :today, false)))";

    public static final String FROM = "FROM inv i LEFT JOIN inv o ON CAST(o.id AS text) = i.original ";

    public static final String ISSUED_BETWEEN = "i.status <> 'draft' AND i.issued >= :from AND i.issued < :to";
}
