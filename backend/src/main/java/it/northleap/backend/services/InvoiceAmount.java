package it.northleap.backend.services;

import it.northleap.backend.entities.ObjectType;

import java.util.Map;

// "amount" è l'importo di quando le fatture non avevano righe: oggi è nascosto, ma API e automazioni lo scrivono ancora. Se
// c'è solo uno dei due, vale anche per l'altro: una fattura senza totale sembra vuota
final class InvoiceAmount {

    private InvoiceAmount() {
    }

    static void align(ObjectType type, Map<String, Object> data) {
        if (!"invoice".equals(type.getKey())) return;
        copyIfMissing(data, "amount", "total");
        copyIfMissing(data, "total", "amount");
    }

    private static void copyIfMissing(Map<String, Object> data, String from, String to) {
        Object value = data.get(from);
        if (!isEmpty(value) && isEmpty(data.get(to))) data.put(to, value);
    }

    private static boolean isEmpty(Object v) {
        return v == null || v.toString().isBlank();
    }
}
