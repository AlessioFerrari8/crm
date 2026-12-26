package it.northleap.backend.services;

import it.northleap.backend.entities.FieldDef;
import it.northleap.backend.entities.FieldType;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.Record;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RecordStatusTest {

    private static Record record(String fieldKey, FieldType type, Map<String, Object> data) {
        FieldDef field = new FieldDef();
        field.setKey(fieldKey);
        field.setType(type);
        ObjectType objectType = new ObjectType();
        objectType.getFields().add(field);
        Record record = new Record();
        record.setObjectType(objectType);
        record.setData(data);
        return record;
    }

    @Test
    void writesTheColumnAndTheField() {
        Map<String, Object> before = Map.of("stage", "prospect", "name", "Tetto");
        Record record = record("stage", FieldType.STATUS, before);

        RecordStatus.write(record, "won");

        assertEquals("won", record.getStatus());
        assertEquals(Map.of("stage", "won", "name", "Tetto"), record.getData());
        // il "prima" di un evento resta il prima
        assertEquals("prospect", before.get("stage"));
    }

    @Test
    void typeWithoutStatusKeepsItsData() {
        Record record = record("name", FieldType.TEXT, Map.of("name", "Tetto"));

        RecordStatus.write(record, "open");

        assertEquals("open", record.getStatus());
        assertEquals(Map.of("name", "Tetto"), record.getData());
    }

    @Test
    void recordNeverFilledInGetsItsStatus() {
        Record record = record("status", FieldType.SELECT, null);

        RecordStatus.write(record, "open");

        assertEquals(Map.of("status", "open"), record.getData());
    }
}
