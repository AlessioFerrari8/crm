package app.crm.services;

import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// i documenti che non si toccano più, secondo le DocumentLockRule. Si blocca nel service, non nella UI: l'API ed anche i
// workflow passano di qui senza guardare i bottoni
@Component
@RequiredArgsConstructor
public class DocumentLockGuard {

    // stato di un preventivo da cui è nata una revisione
    static final String SUPERSEDED = "superseded";

    private final List<DocumentLockRule> rules;

    // righe, conversioni, unione, eliminazione: toccano il documento intero
    public void assertUnlocked(Record record) {
        assertUnlocked(locks(List.of(record)), record);
    }

    public void assertEditable(Record record, Collection<String> changedKeys, WriteOrigin origin) {
        assertEditable(locks(List.of(record)), record, changedKeys, origin);
    }

    // i blocchi di più record dello stesso tipo, letti in una volta
    Map<UUID, List<DocumentLockRule.Lock>> locks(Collection<Record> records) {
        Map<UUID, List<DocumentLockRule.Lock>> found = new HashMap<>();
        if (records.isEmpty()) return found;
        String objectKey = records.iterator().next().getObjectType().getKey();
        for (DocumentLockRule rule : rules) {
            if (!rule.supports(objectKey)) continue;
            rule.locks(records).forEach((id, lock) -> found.computeIfAbsent(id, k -> new ArrayList<>()).add(lock));
        }
        return found;
    }

    void assertUnlocked(Map<UUID, List<DocumentLockRule.Lock>> locks, Record record) {
        locks.getOrDefault(record.getId(), List.of()).stream().findFirst().ifPresent(DocumentLockGuard::refuse);
    }

    void assertEditable(Map<UUID, List<DocumentLockRule.Lock>> locks, Record record, Collection<String> changedKeys,
                        WriteOrigin origin) {
        locks.getOrDefault(record.getId(), List.of()).stream()
                .filter(lock -> changedKeys.stream().anyMatch(key -> !lock.allows(key, origin)))
                .findFirst().ifPresent(DocumentLockGuard::refuse);
    }

    private static void refuse(DocumentLockRule.Lock lock) {
        throw new ApiException(HttpStatus.BAD_REQUEST, lock.code());
    }
}
