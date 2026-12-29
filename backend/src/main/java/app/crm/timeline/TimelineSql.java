package app.crm.timeline;

import app.crm.services.today.TodaySql;

// Pezzi di SQL in comune. Vogliono il parametro :zone
final class TimelineSql {

    private TimelineSql() {
    }

    // l'istante di una data scritta nel jsonb. Un giorno senza ora comincia a mezzanotte; un testo che non è una data vale NULL
    static String moment(String field) {
        String text = "r.data->>'" + field + "'";
        return "coalesce(" + TodaySql.instant(text) + ", CAST(" + TodaySql.day(text) + " AS timestamp) AT TIME ZONE :zone)";
    }

    // quando finisce un evento: senza fine conta l'inizio, tutto il giorno arriva a mezzanotte
    static final String EVENT_END = "greatest(coalesce(" + moment("end") + ", " + moment("start") + "), "
            + "CASE WHEN r.data->>'allDay' = 'true' THEN " + moment("start") + " + interval '1 day' END)";

    static final String TASK_OPEN = "coalesce(r.status, '') NOT IN ('done', 'completed', 'completato')";

    // l'assegnatario, altrimenti il proprietario. Un assegnatario scritto male non è nessuno
    static final String PERSON = "(SELECT coalesce(nullif(u.name, ''), u.email) FROM users u WHERE u.id = "
            + "CASE WHEN coalesce(r.data->>'assignee', '') = '' THEN r.owner_id "
            + "WHEN pg_input_is_valid(r.data->>'assignee', 'uuid') THEN CAST(r.data->>'assignee' AS uuid) END)";
}
