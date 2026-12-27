package app.crm.exceptions;

import app.crm.entities.FieldDef;
import org.springframework.http.HttpStatus;

import java.util.HashMap;
import java.util.Map;

// un valore che il campo non accetta. I parametri: key e field (l'etichetta), più quelli della frase
public class RecordValidationException extends ApiException {

    public RecordValidationException(String code, FieldDef field) {
        this(code, field, Map.of());
    }

    public RecordValidationException(String code, FieldDef field, Map<String, Object> params) {
        super(HttpStatus.BAD_REQUEST, code, with(field, params));
    }

    private static Map<String, Object> with(FieldDef field, Map<String, Object> params) {
        Map<String, Object> all = new HashMap<>(params);
        all.put("key", field.getKey());
        all.put("field", field.getLabel());
        return all;
    }
}
