package app.crm.services;

import app.crm.dtos.AuditLogView;
import app.crm.entities.AuditLog;
import app.crm.entities.FieldDef;
import app.crm.entities.Record;
import app.crm.repositories.AuditLogRepository;
import app.crm.repositories.ObjectTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Porting di AuditQueryService (audit.module.ts). Quattro combinazioni di filtro possibili
// (resource/resourceId entrambi, uno solo, nessuno) - quattro query dedicate invece di una
// query dinamica, più semplice per così poche varianti.
@Service
@RequiredArgsConstructor
public class AuditQueryService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectTypeRepository objectTypeRepository;

    // i campi nascosti mancano solo dalla risposta: la riga salvata resta intera
    @Transactional(readOnly = true)
    public List<AuditLogView> list(String resource, String resourceId) {
        Map<String, Set<String>> hidden = new HashMap<>();
        return find(resource, resourceId).stream().map(l -> AuditLogView.from(l,
                without(hidden.computeIfAbsent(l.getResource(), this::hiddenKeys), l.getDiff()))).toList();
    }

    // il codice di accettazione è una chiave, e non esce nemmeno se qualcuno rende visibile il suo campo
    private Set<String> hiddenKeys(String objectKey) {
        Set<String> keys = new HashSet<>(Record.PRIVATE_KEYS);
        objectTypeRepository.findByKey(objectKey).ifPresent(type -> type.getFields().stream()
                .filter(FieldDef::isHidden).map(FieldDef::getKey).forEach(keys::add));
        return keys;
    }

    // i campi stanno dentro before e after, e dentro set nelle vecchie modifiche di massa
    private static Map<String, Object> without(Set<String> hidden, Map<String, Object> diff) {
        if (diff == null) return null;
        Map<String, Object> out = new LinkedHashMap<>(diff);
        out.replaceAll((side, value) -> {
            if (!(value instanceof Map<?, ?> fields)) return value;
            Map<Object, Object> rest = new LinkedHashMap<>(fields);
            rest.keySet().removeAll(hidden);
            return rest;
        });
        return out;
    }

    private List<AuditLog> find(String resource, String resourceId) {
        if (resource != null && resourceId != null) {
            return auditLogRepository.findTop100ByResourceAndResourceIdOrderByCreatedAtDesc(resource, resourceId);
        }
        if (resource != null) {
            return auditLogRepository.findTop100ByResourceOrderByCreatedAtDesc(resource);
        }
        if (resourceId != null) {
            return auditLogRepository.findTop100ByResourceIdOrderByCreatedAtDesc(resourceId);
        }
        return auditLogRepository.findTop100ByOrderByCreatedAtDesc();
    }
}
