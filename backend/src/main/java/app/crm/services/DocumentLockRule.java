package app.crm.services;

import app.crm.entities.Record;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// quando un documento non si tocca più, e quali campi restano liberi. Una funzione che blocca qualcosa registra il suo bean
public interface DocumentLockRule {

    // code: il motivo, in messages/. freeForAll: campi che può ancora scrivere chi può modificare il record. freeForSystem:
    // campi che può scrivere solo il programma, automazioni comprese: "scaduta" su una fattura trasmessa la mette una di quelle
    record Lock(String code, Set<String> freeForAll, Set<String> freeForSystem) {

        boolean allows(String key, WriteOrigin origin) {
            return freeForAll.contains(key) || ((origin == WriteOrigin.SYSTEM || origin == WriteOrigin.WORKFLOW) && freeForSystem.contains(key));
        }
    }

    boolean supports(String objectKey);

    Optional<Lock> lock(Record record);

    // per le modifiche di massa: chi legge il database lo fa una volta per tutti
    default Map<UUID, Lock> locks(Collection<Record> records) {
        Map<UUID, Lock> locks = new HashMap<>();
        records.forEach(r -> lock(r).ifPresent(l -> locks.put(r.getId(), l)));
        return locks;
    }
}
