package app.crm.services;

import app.crm.entities.Record;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

// Quali record di un tipo vede un attore: i suoi e quelli in cui compare in uno dei campi utente. La stessa regola in una
// query (toSql) e su un record già letto (matches). ownerId null = tutti
public record ScopeFilter(UUID ownerId, List<String> userFields) {

    public static final ScopeFilter ALL = new ScopeFilter(null, List.of());

    // con un parametro per nome, che vale ownerId e va aggiunto da chi chiama quando non è null
    public String toSql(String alias, String param) {
        return sql(alias, () -> ":" + param);
    }

    // con i parametri per posizione, aggiunti in coda a params
    public String toSql(String alias, List<Object> params) {
        return sql(alias, () -> {
            params.add(ownerId);
            return "?";
        });
    }

    // userFields arriva solo dalle RecordAccessPolicy registrate: è l'unico testo che entra nella query
    private String sql(String alias, Supplier<String> me) {
        if (ownerId == null) return "TRUE";
        StringBuilder sql = new StringBuilder("(").append(alias).append(".owner_id = ").append(me.get());
        for (String field : userFields) {
            sql.append(" OR ").append(alias).append(".data->>'").append(field).append("' = CAST(").append(me.get()).append(" AS text)");
        }
        return sql.append(")").toString();
    }

    public boolean matches(Record record) {
        if (ownerId == null || ownerId.equals(record.getOwnerId())) return true;
        Map<String, Object> data = record.getData();
        return data != null && userFields.stream().anyMatch(field -> ownerId.toString().equals(data.get(field)));
    }
}
