package it.northleap.backend.services.today;

// Pezzi di SQL sui valori del jsonb. Un valore scritto male (import vecchi, chiamanti che saltano la validazione) vale
// NULL invece di far fallire tutta la query. pg_input_is_valid c'è da PostgreSQL 16, quello del docker-compose: costa
// un decimo di un'espressione regolare e scarta anche le date che non esistono
public final class TodaySql {

    private static final String NUMBER = "'^-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?$'";

    private TodaySql() {
    }

    // il giorno di un testo ISO nel fuso :zone, come 'YYYY-MM-DD' confrontabile come stringa
    public static String day(String text) {
        return "CASE WHEN " + text + " LIKE '____-__-__' AND pg_input_is_valid(" + text + ", 'date') THEN " + text
                + " WHEN " + isInstant(text)
                + " THEN to_char(CAST(" + text + " AS timestamptz) AT TIME ZONE :zone, 'YYYY-MM-DD') END";
    }

    public static String instant(String text) {
        return "CASE WHEN " + isInstant(text) + " THEN CAST(" + text + " AS timestamptz) END";
    }

    private static String isInstant(String text) {
        return text + " LIKE '____-__-__T%' AND pg_input_is_valid(" + text + ", 'timestamptz')";
    }

    public static String money(String text) {
        return "CASE WHEN " + text + " ~ " + NUMBER + " THEN round(CAST(" + text + " AS numeric), 2) END";
    }

    // una colonna timestamp nella stessa forma delle date salvate nel jsonb
    public static String iso(String column) {
        return "to_char(" + column + " AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"')";
    }
}
