package app.crm.services;

import app.crm.entities.Record;

// quello che una funzione fa quando un record si salva, si elimina o si ripristina. Gira nella stessa transazione, in ordine
// di @Order: un'eccezione annulla tutto
public interface RecordHook {

    boolean supports(String objectKey);

    // prima del controllo dei blocchi. Una chiave tolta da changedKeys la gestisce l'hook: nel record resta il valore di prima
    default void intercept(RecordChange change) {
    }

    default void beforeSave(RecordChange change) {
    }

    default void afterSave(RecordChange change) {
    }

    default void beforeDelete(Record record) {
    }

    default void afterDelete(Record record) {
    }

    default void afterRestore(Record record) {
    }
}
