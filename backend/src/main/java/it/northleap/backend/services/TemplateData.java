package it.northleap.backend.services;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// I dati di un record per un template: una copia, non l'originale. In OGNL anche leggere una proprietà può chiamare un metodo
// (r.tags.clear svuota la lista), e l'originale è la mappa che Hibernate salva
final class TemplateData {

    private TemplateData() { }

    static Map<String, Object> copyOf(Map<String, Object> data) {
        Map<String, Object> copy = new LinkedHashMap<>();
        if (data != null) data.forEach((k, v) -> copy.put(k, copyValue(v)));
        return copy;
    }

    @SuppressWarnings("unchecked") // jsonb: le chiavi sono sempre stringhe
    private static Object copyValue(Object value) {
        if (value instanceof Map<?, ?> m) return copyOf((Map<String, Object>) m);
        if (value instanceof List<?> l) return new ArrayList<>(l.stream().map(TemplateData::copyValue).toList());
        return value;
    }
}
