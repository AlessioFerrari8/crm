package it.northleap.backend.services;

import it.northleap.backend.entities.FieldDef;
import it.northleap.backend.entities.FieldType;
import it.northleap.backend.entities.Record;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// lo stato di un record sta nella colonna (liste, filtri) e nel suo campo dentro data (scheda, validazione), e al
// salvataggio la colonna si ricalcola da data. Chi cambia lo stato da codice passa di qui: scrivere solo la colonna
// vuol dire perderlo alla prima modifica
public final class RecordStatus {

    private RecordStatus() {
    }

    // il primo campo di tipo STATUS (stage, nelle opportunità), o quello che si chiama status
    public static Optional<FieldDef> field(List<FieldDef> fields) {
        return fields.stream().filter(f -> f.getType() == FieldType.STATUS).findFirst()
                .or(() -> fields.stream().filter(f -> "status".equals(f.getKey())).findFirst());
    }

    public static void write(Record record, String status) {
        record.setStatus(status);
        field(record.getObjectType().getFields()).ifPresent(f -> {
            // mappa nuova: quella vecchia può essere il "prima" di un evento o dell'audit
            Map<String, Object> data = new LinkedHashMap<>(record.getData() != null ? record.getData() : Map.of());
            data.put(f.getKey(), status);
            record.setData(data);
        });
    }
}
