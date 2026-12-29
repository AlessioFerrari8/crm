package app.crm.timeline;

import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.Record;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

// Chi sta intorno a un record: il suo cliente e i record che lo citano
@Service
public class RecordRelations {

    // company e contact possono mancare. Sono gli id scritti nel record: i permessi li guarda chi li usa
    public record Party(UUID company, UUID contact) {
    }

    public Party partyOf(Record record) {
        String type = record.getObjectType().getKey();
        return new Party("company".equals(type) ? record.getId() : target(record, "company"),
                "contact".equals(type) ? record.getId() : target(record, "contact"));
    }

    // il campo che si chiama come il tipo a cui punta, altrimenti il primo che ci punta
    private static UUID target(Record record, String type) {
        List<FieldDef> fields = record.getObjectType().getFields().stream()
                .filter(f -> f.getType() == FieldType.RELATION && f.getConfig() != null
                        && type.equals(f.getConfig().get("targetObject")))
                .sorted((a, b) -> Boolean.compare(type.equals(b.getKey()), type.equals(a.getKey()))).toList();
        for (FieldDef field : fields) {
            Object value = record.getData() == null ? null : record.getData().get(field.getKey());
            if (value instanceof List<?> many) value = many.isEmpty() ? null : many.getFirst();
            UUID id = uuid(value);
            if (id != null) return id;
        }
        return null;
    }

    private static UUID uuid(Object value) {
        try {
            return value == null ? null : UUID.fromString(value.toString());
        } catch (IllegalArgumentException e) {
            return null; // un vecchio valore scritto a mano
        }
    }
}
