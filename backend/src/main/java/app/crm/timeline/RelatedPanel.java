package app.crm.timeline;

import app.crm.entities.FieldType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// I record di un tipo che citano quello aperto in un campo. values è come sta nel record, da scrivere secondo il tipo della colonna
public record RelatedPanel(String objectKey, String label, String field, String fieldLabel, long count, boolean canCreate,
                           List<Column> columns, List<Row> rows) {

    public record Column(String key, String label, FieldType type) {
    }

    public record Row(UUID id, String title, String status, Map<String, Object> values) {
    }
}
