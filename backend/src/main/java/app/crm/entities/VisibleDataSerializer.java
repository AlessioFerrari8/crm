package app.crm.entities;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

import java.util.Map;

// i dati di un record come escono dal programma, senza Record.PRIVATE_KEYS
class VisibleDataSerializer extends ValueSerializer<Map<String, Object>> {

    @Override
    public void serialize(Map<String, Object> data, JsonGenerator out, SerializationContext context) {
        out.writePOJO(Record.visible(data));
    }
}
