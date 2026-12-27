package app.crm.dtos;

// la numerazione di un tipo. year è null per una serie che non riparte ogni anno, lastUsed finché non c'è un documento;
// example è il prossimo numero come verrà scritto
public record NumberingView(String type, String name, Integer year, Long lastUsed, long next, String example) {
}
