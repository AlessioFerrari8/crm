package app.crm.services;

import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;

import java.util.List;
import java.util.Optional;

// lo stato di un record sta nella colonna (liste, filtri) e nel suo campo dentro data (scheda, validazione), e al
// salvataggio la colonna si ricalcola da data. Chi cambia lo stato da codice lo dice in WriteOptions.status, e RecordWriter
// scrive tutti e due
public final class RecordStatus {

    private RecordStatus() {
    }

    // il primo campo di tipo STATUS (stage, nelle opportunità), o quello che si chiama status
    public static Optional<FieldDef> field(List<FieldDef> fields) {
        return fields.stream().filter(f -> f.getType() == FieldType.STATUS).findFirst()
                .or(() -> fields.stream().filter(f -> "status".equals(f.getKey())).findFirst());
    }
}
