package app.crm.services;

import app.crm.modules.ModuleService;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.PermAction;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

// Chi può leggere e chi può scrivere un record, deciso in un posto solo: permesso sul tipo più scope OWN. Ogni strada
// che parte da un id di record (REST, PDF, MCP, file, link, note, tag, righe, ore, revisioni, merge) passa di qui.
// Prima ogni service aveva il suo controllo e quasi tutti guardavano il permesso ma non lo scope.
// TEAM vale come ALL finché non esiste il concetto di team (vedi PermScope)
@Service
public class RecordAccessService {

    private final RecordRepository recordRepository;
    private final RbacService rbacService;
    private final Map<String, List<String>> userFields;
    private final ModuleService moduleService;

    public RecordAccessService(RecordRepository recordRepository, RbacService rbacService, List<RecordAccessPolicy> policies,
                               ModuleService moduleService) {
        this.recordRepository = recordRepository;
        this.rbacService = rbacService;
        this.moduleService = moduleService;
        this.userFields = policies.stream().collect(Collectors.groupingBy(RecordAccessPolicy::objectKey,
                Collectors.flatMapping(p -> p.userFields().stream(), Collectors.toList())));
    }

    // permesso sul tipo, che dev'essere acceso. Lo scope che torna va applicato da chi fa una query: vedi scopeFilter
    public PermScope authorize(Actor actor, String objectKey, PermAction action) {
        RbacService.Resolution resolution = rbacService.resolve(actor.roleIds(), objectKey, action);
        if (!resolution.allowed()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "RECORD_PERMISSION_DENIED",
                    Map.of("resource", objectKey, "action", action.name()));
        }
        moduleService.assertTypeEnabled(objectKey);
        return resolution.scope();
    }

    // per chi elenca più tipi: vuoto se il tipo è spento o l'attore non lo può leggere
    public Optional<PermScope> readScope(Actor actor, String objectKey) {
        RbacService.Resolution resolution = rbacService.resolve(actor.roleIds(), objectKey, PermAction.READ);
        return resolution.allowed() && moduleService.isTypeEnabled(objectKey)
                ? Optional.of(resolution.scope()) : Optional.empty();
    }

    // chi si può leggere e modificare: con scope OWN i propri record e quelli assegnati (vedi RecordAccessPolicy). Vale per
    // ogni tipo di attore: nessun record ha per proprietario una API key, quindi con scope OWN una chiave non vede niente
    public ScopeFilter scopeFilter(Actor actor, PermScope scope, String objectKey) {
        return scope == PermScope.OWN ? new ScopeFilter(actor.id(), userFields.getOrDefault(objectKey, List.of())) : ScopeFilter.ALL;
    }

    // chi si può eliminare, ripristinare e unire a un altro: con scope OWN solo i propri, anche se assegnati a qualcuno
    public ScopeFilter removalFilter(Actor actor, PermScope scope) {
        return scope == PermScope.OWN ? new ScopeFilter(actor.id(), List.of()) : ScopeFilter.ALL;
    }

    // 404 e non 403 fuori dallo scope: con OWN i record degli altri non esistono
    public Record assertReadable(Actor actor, UUID recordId) {
        Record record = existing(recordId);
        String key = record.getObjectType().getKey();
        if (!scopeFilter(actor, authorize(actor, key, PermAction.READ), key).matches(record)) {
            throw notFound();
        }
        return record;
    }

    public Record assertWritable(Actor actor, UUID recordId) {
        Record record = existing(recordId);
        assertWritable(actor, authorize(actor, record.getObjectType().getKey(), PermAction.WRITE), record);
        return record;
    }

    // scope: quello che authorize ha dato per WRITE
    public void assertWritable(Actor actor, PermScope scope, Record record) {
        assertMatches(actor, scopeFilter(actor, scope, record.getObjectType().getKey()), record, "RECORD_WRITE_NOT_YOURS");
    }

    public void assertRemovable(Actor actor, PermScope scope, Record record) {
        assertMatches(actor, removalFilter(actor, scope), record, "RECORD_DELETE_NOT_YOURS");
    }

    // 403 solo a chi il record lo vede già, agli altri non si dice che esiste
    private void assertMatches(Actor actor, ScopeFilter filter, Record record, String code) {
        if (filter.matches(record)) return;
        throw readable(actor).test(record) ? new ApiException(HttpStatus.FORBIDDEN, code) : notFound();
    }

    // per filtrare una lista: il permesso si risolve una volta per tipo, non una per record
    public Predicate<Record> readable(Actor actor) {
        Map<String, Optional<PermScope>> byType = new HashMap<>();
        return record -> {
            String key = record.getObjectType().getKey();
            Optional<PermScope> scope = byType.computeIfAbsent(key, k -> readScope(actor, k));
            return scope.isPresent() && scopeFilter(actor, scope.get(), key).matches(record);
        };
    }

    private Record existing(UUID recordId) {
        return recordRepository.findByIdAndIsDeletedFalse(recordId)
                .orElseThrow(RecordAccessService::notFound);
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RECORD_NOT_FOUND");
    }
}
