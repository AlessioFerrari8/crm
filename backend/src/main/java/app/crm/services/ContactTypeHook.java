package app.crm.services;

import app.crm.entities.FieldDef;
import org.springframework.stereotype.Component;

import java.util.Map;

// Un contatto collegato a un'azienda è una persona di quell'azienda, non un cliente privato. Tocca solo il tipo proposto alla
// creazione, e solo quando il collegamento è nuovo: chi poi rimette "privato" a mano ha ragione lui
@Component
public class ContactTypeHook implements RecordHook {

    private static final String COMPANY = "company";

    @Override
    public boolean supports(String objectKey) {
        return "contact".equals(objectKey);
    }

    @Override
    public void beforeSave(RecordChange change) {
        Map<String, Object> data = change.data();
        if (data.get(COMPANY) == null || !change.changedKeys().contains(COMPANY)) return;
        if (!change.created() && change.changedKeys().contains("type")) return;
        change.type().getFields().stream()
                .filter(f -> "type".equals(f.getKey()) && f.getDefaultValue() != null && accepts(f))
                .filter(f -> String.valueOf(f.getDefaultValue()).equals(data.get("type")))
                .findFirst().ifPresent(f -> data.put("type", COMPANY));
    }

    // le opzioni del campo si possono cambiare dalle impostazioni
    private static boolean accepts(FieldDef type) {
        return type.getOptions() != null && type.getOptions().stream().anyMatch(o -> COMPANY.equals(o.get("value")));
    }
}
