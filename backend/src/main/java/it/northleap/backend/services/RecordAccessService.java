package it.northleap.backend.services;

import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.exceptions.RbacDeniedException;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.PermAction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

// Chi può leggere e chi può scrivere un record, deciso in un posto solo: permesso sul tipo più scope OWN. Ogni strada
// che parte da un id di record (REST, PDF, MCP, file, link, note, tag, righe, ore, revisioni, merge) passa di qui.
// Prima ogni service aveva il suo controllo e quasi tutti guardavano il permesso ma non lo scope.
// TEAM vale come ALL finché non esiste il concetto di team (vedi PermScope)
@Service
@RequiredArgsConstructor
public class RecordAccessService {

    private final RecordRepository recordRepository;
    private final RbacService rbacService;

    // permesso sul tipo. Lo scope che torna va applicato da chi fa una query: vedi ownerFilter
    public PermScope authorize(Actor actor, String objectKey, PermAction action) {
        RbacService.Resolution resolution = rbacService.resolve(actor.roleIds(), objectKey, action);
        if (!resolution.allowed()) {
            throw new RbacDeniedException("Permesso negato: " + action + " su " + objectKey);
        }
        return resolution.scope();
    }

    // il proprietario a cui limitare una query, null = nessun limite. Vale per ogni tipo di attore: nessun record ha
    // per proprietario una API key, quindi con scope OWN una chiave non vede niente (era: vedeva tutto)
    public static UUID ownerFilter(Actor actor, PermScope scope) {
        return scope == PermScope.OWN ? actor.id() : null;
    }

    public static boolean inScope(Actor actor, PermScope scope, Record record) {
        return scope != PermScope.OWN || actor.id().equals(record.getOwnerId());
    }

    // 404 e non 403 fuori dallo scope: con OWN i record degli altri non esistono
    public Record assertReadable(Actor actor, UUID recordId) {
        Record record = existing(recordId);
        PermScope scope = authorize(actor, record.getObjectType().getKey(), PermAction.READ);
        if (!inScope(actor, scope, record)) {
            throw new NotFoundException("Record non trovato");
        }
        return record;
    }

    public Record assertWritable(Actor actor, UUID recordId) {
        Record record = existing(recordId);
        PermScope scope = authorize(actor, record.getObjectType().getKey(), PermAction.WRITE);
        if (!inScope(actor, scope, record)) {
            throw new RbacDeniedException("Puoi modificare solo i tuoi record");
        }
        return record;
    }

    // per filtrare una lista: il permesso si risolve una volta per tipo, non una per record
    public Predicate<Record> readable(Actor actor) {
        Map<String, RbacService.Resolution> byType = new HashMap<>();
        return record -> {
            RbacService.Resolution resolution = byType.computeIfAbsent(record.getObjectType().getKey(),
                    key -> rbacService.resolve(actor.roleIds(), key, PermAction.READ));
            return resolution.allowed() && inScope(actor, resolution.scope(), record);
        };
    }

    private Record existing(UUID recordId) {
        return recordRepository.findByIdAndIsDeletedFalse(recordId)
                .orElseThrow(() -> new NotFoundException("Record non trovato"));
    }
}
