package app.crm.services;

import app.crm.authz.AbstractAuthzTest;
import app.crm.dtos.BulkAction;
import app.crm.dtos.BulkRecordsRequest;
import app.crm.dtos.HistoryEntry;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.AuditLog;
import app.crm.entities.EInvoice;
import app.crm.entities.EInvoiceStatus;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.events.RecordCreatedEvent;
import app.crm.events.RecordDeletedEvent;
import app.crm.events.RecordUpdatedEvent;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.RecordValidationException;
import app.crm.repositories.AuditLogRepository;
import app.crm.repositories.EInvoiceRepository;
import app.crm.repositories.RecordLinkRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RecordApplicationEvents
class RecordWriterTest extends AbstractAuthzTest {

    private static final List<String> CALLS = new ArrayList<>();
    private static Consumer<RecordChange> intercept;
    private static Consumer<RecordChange> beforeSave;
    private static Consumer<RecordChange> afterSave;

    private record Probe(String name) implements RecordHook {
        @Override public boolean supports(String objectKey) { return !"product".equals(objectKey); }
        @Override public void intercept(RecordChange c) { CALLS.add(name + ".intercept"); if (first()) intercept.accept(c); }
        @Override public void beforeSave(RecordChange c) { CALLS.add(name + ".beforeSave"); if (first()) beforeSave.accept(c); }
        @Override public void afterSave(RecordChange c) { CALLS.add(name + ".afterSave"); if (first()) afterSave.accept(c); }
        @Override public void beforeDelete(Record r) { CALLS.add(name + ".beforeDelete"); }
        @Override public void afterDelete(Record r) { CALLS.add(name + ".afterDelete"); }
        @Override public void afterRestore(Record r) { CALLS.add(name + ".afterRestore"); }
        private boolean first() { return "a".equals(name); }
    }

    @TestConfiguration
    static class Hooks {
        @Bean @Order(2) RecordHook second() { return new Probe("b"); }
        // chiede RecordWriter: un hook deve poter scrivere altri record
        @Bean @Order(1) RecordHook first(RecordWriter writer) { return new Probe("a"); }
    }

    @Autowired private RecordWriter writer;
    @Autowired private RecordsService recordsService;
    @Autowired private RecordHistoryService history;
    @Autowired private AuditLogRepository audit;
    @Autowired private EInvoiceRepository eInvoices;
    @Autowired private RecordLinkRepository links;
    @Autowired private TransactionTemplate tx;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private ApplicationEvents published;

    private User owner;
    private Actor me;

    @BeforeEach
    void reset() {
        intercept = beforeSave = afterSave = c -> { };
        owner = user(systemRole("owner"));
        me = actor(owner);
        CALLS.clear();
    }

    private Record create(Actor actor, String type, Map<String, Object> data, WriteOrigin origin) {
        return tx.execute(s -> writer.create(actor, objectTypes.findByKey(type).orElseThrow(), data, WriteOptions.of(origin, null)));
    }

    private Record update(Actor actor, Record r, Map<String, Object> patch, WriteOptions options) {
        return tx.execute(s -> writer.update(actor, records.findById(r.getId()).orElseThrow(), patch, options));
    }

    private Record update(Actor actor, Record r, Map<String, Object> patch, WriteOrigin origin) {
        return update(actor, r, patch, WriteOptions.of(origin, null));
    }

    private Record transmitted(Object... data) {
        Record invoice = record("invoice", owner, data);
        EInvoice e = new EInvoice();
        e.setInvoice(invoice);
        e.setXml("<xml/>");
        e.setStatus(EInvoiceStatus.SENT);
        e.setFilename("IT" + UUID.randomUUID().toString().substring(0, 8) + "_1.xml");
        eInvoices.save(e);
        return invoice;
    }

    private List<AuditLog> audit(String type, Record r) {
        return audit.findTop100ByResourceAndResourceIdOrderByCreatedAtDesc(type, r.getId().toString());
    }

    private static UpsertRecordDto dto(Map<String, Object> data) {
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(data);
        return dto;
    }

    @Test
    void hooksRunInOrderAroundEveryWrite() {
        beforeSave = c -> c.data().put("notes", "scritta dall'hook");
        Set<String> seen = new HashSet<>();
        afterSave = c -> seen.addAll(c.changedKeys());
        Record r = recordsService.create(me, "company", dto(Map.of("name", "Rossi")), null);
        assertThat(CALLS).containsExactly("a.intercept", "b.intercept", "a.beforeSave", "b.beforeSave", "a.afterSave", "b.afterSave");
        assertThat(reload(r).getData()).containsEntry("notes", "scritta dall'hook");
        assertThat(seen).contains("name", "notes");

        CALLS.clear();
        recordsService.remove(me, "company", r.getId(), null);
        recordsService.restore(me, "company", r.getId(), null);
        assertThat(CALLS).containsExactly("a.beforeDelete", "b.beforeDelete", "a.afterDelete", "b.afterDelete", "a.afterRestore", "b.afterRestore");
        assertThat(published.stream(RecordCreatedEvent.class).filter(e -> e.record().getId().equals(r.getId()))).hasSize(1);
        assertThat(audit("company", r)).extracting(AuditLog::getAction).containsExactly("restore", "delete", "create");
    }

    @Test
    void aHookThatThrowsUndoesEverythingNumberIncluded() {
        long last = number(create(me, "invoice", Map.of("total", 10), WriteOrigin.USER));
        String notes = "n" + UUID.randomUUID();
        afterSave = c -> { throw new IllegalStateException("no"); };
        assertThatThrownBy(() -> create(me, "invoice", Map.of("total", 10, "notes", notes), WriteOrigin.USER)).hasMessage("no");
        assertThat(records.findAll()).noneMatch(r -> notes.equals(r.getData().get("notes")));

        afterSave = c -> { };
        assertThat(number(create(me, "invoice", Map.of("total", 10), WriteOrigin.USER))).isEqualTo(last + 1);
    }

    private static long number(Record invoice) {
        String number = invoice.getData().get("number").toString();
        return Long.parseLong(number.substring(number.lastIndexOf('-') + 1));
    }

    @Test
    void aTransmittedInvoiceStaysClosedExceptForTheFreeFields() {
        Record invoice = transmitted("number", "L-1", "total", "1.220,50", "status", "sent");

        // la scheda rimanda tutto, anche il totale scritto in un altro modo, e l'importo mancante si ricava dal totale
        update(me, invoice, Map.of("notes", "chiama lunedì", "number", "L-1", "total", 1220.5, "dueDate", ""), WriteOrigin.USER);
        assertThat(reload(invoice).getData()).containsEntry("notes", "chiama lunedì");

        for (WriteOrigin origin : List.of(WriteOrigin.USER, WriteOrigin.API)) {
            assertThatThrownBy(() -> update(me, invoice, Map.of("status", "paid"), origin))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVOICE_LOCKED"));
        }
        assertThatThrownBy(() -> update(me, invoice, Map.of(), new WriteOptions("Altro titolo", null, null, null, WriteOrigin.USER, true)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> recordsService.remove(me, "invoice", invoice.getId(), null)).isInstanceOf(ApiException.class);

        update(Actor.SYSTEM, invoice, Map.of("status", "paid", "dueDate", "2026-12-31"), WriteOrigin.SYSTEM);
        assertThat(reload(invoice).getStatus()).isEqualTo("paid");
        assertThat(audit("invoice", invoice).getFirst().getActorType()).isEqualTo("system");
    }

    @Test
    void aKeyTakenOverByAHookNeverReachesTheLock() {
        Record invoice = transmitted("number", "L-2", "total", 100, "status", "sent");
        intercept = c -> c.changedKeys().remove("status");
        update(me, invoice, Map.of("status", "paid", "notes", "incassata"), WriteOrigin.USER);
        assertThat(reload(invoice).getStatus()).isEqualTo("sent");
        assertThat(reload(invoice).getData()).containsEntry("status", "sent").containsEntry("notes", "incassata");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aMassChangeIsOneFullWritePerRecord() {
        List<Record> companies = IntStream.range(0, 50).mapToObj(i -> record("company", owner, "name", "Ditta " + i)).toList();
        assertThat(recordsService.bulk(me, "company", bulk(companies, BulkAction.UPDATE, Map.of("industry", "Edilizia")), null).affected())
                .isEqualTo(50);
        Set<UUID> ids = new HashSet<>(companies.stream().map(Record::getId).toList());
        assertThat(published.stream(RecordUpdatedEvent.class).filter(e -> ids.contains(e.record().getId()))).hasSize(50);
        assertThat(CALLS).filteredOn("b.afterSave"::equals).hasSize(50);
        for (Record r : companies) {
            Map<String, Object> diff = audit("company", r).getFirst().getDiff();
            assertThat((Map<String, Object>) diff.get("after")).containsExactly(Map.entry("industry", "Edilizia"));
            assertThat((Map<String, Object>) diff.get("before")).containsOnlyKeys("industry");
        }

        recordsService.bulk(me, "company", bulk(companies, BulkAction.DELETE, null), null);
        assertThat(published.stream(RecordDeletedEvent.class).filter(e -> ids.contains(e.record().getId()))).hasSize(50);
        assertThat(CALLS).filteredOn("b.afterDelete"::equals).hasSize(50);
    }

    // quello che è uguale per tutti (blocchi, collegamenti, permessi, record collegato) si legge una volta
    @Test
    void aMassChangeDoesNotQueryForEveryRecord() {
        Record customer = record("company", owner, "name", "Cliente");
        assertThat(queries(30, customer)).isEqualTo(queries(3, customer));
    }

    private Map<String, Long> queries(int size, Record customer) {
        List<Record> invoices = IntStream.range(0, size).mapToObj(i -> record("invoice", owner, "number", "B-" + i)).toList();
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        recordsService.bulk(me, "invoice", bulk(invoices, BulkAction.UPDATE, Map.of("company", customer.getId().toString())), null);
        // le automazioni leggono per conto loro, dopo ogni evento
        Map<String, Long> count = new HashMap<>();
        for (String query : statistics.getQueries()) {
            if (!query.contains("Workflow")) count.put(query, statistics.getQueryStatistics(query).getExecutionCount());
        }
        statistics.setStatisticsEnabled(false);
        assertThat(links.findBySource_Id(invoices.getLast().getId())).hasSize(1);
        return count;
    }

    @Test
    void oneRefusedRecordStopsTheWholeMassChange() {
        Record free = record("invoice", owner, "number", "M-1");
        Record locked = transmitted("number", "M-2");
        assertThatThrownBy(() -> recordsService.bulk(me, "invoice", bulk(List.of(free, locked), BulkAction.UPDATE,
                Map.of("paymentTerms", "30 giorni")), null)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> recordsService.bulk(me, "invoice", bulk(List.of(free, locked), BulkAction.DELETE, null), null))
                .isInstanceOf(ApiException.class);
        assertThat(reload(free).getData()).doesNotContainKey("paymentTerms");
        assertThat(reload(free).isDeleted()).isFalse();
        assertThat(published.stream(RecordUpdatedEvent.class).filter(e -> e.record().getId().equals(free.getId()))).isEmpty();
    }

    private static BulkRecordsRequest bulk(List<Record> of, BulkAction action, Map<String, Object> set) {
        BulkRecordsRequest req = new BulkRecordsRequest();
        req.setIds(of.stream().map(Record::getId).toList());
        req.setAction(action);
        req.setSet(set);
        return req;
    }

    @Test
    void onlyTheProgramWritesReadonlyFieldsAndUnreadableTargets() {
        Record quote = record("quote", owner, "number", "Q-1");
        Actor limited = actor(user(role(rw("contact", PermScope.ALL), rw("company", PermScope.OWN))));
        Record contact = record("contact", owner, "firstName", "Ada");
        String company = record("company", owner, "name", "Non sua").getId().toString();

        for (WriteOrigin origin : List.of(WriteOrigin.USER, WriteOrigin.API, WriteOrigin.MCP)) {
            update(me, quote, Map.of("total", 5), origin);
            assertThat(reload(quote).getData()).doesNotContainKey("total");
            assertThatThrownBy(() -> update(limited, contact, Map.of("company", company), origin)).isInstanceOf(RecordValidationException.class);
        }
        update(Actor.SYSTEM, quote, Map.of("total", 5), WriteOrigin.WORKFLOW);
        assertThat(reload(quote).getData()).containsKey("total");
        update(Actor.SYSTEM, contact, Map.of("company", company), WriteOrigin.MAIL);
        assertThat(links.findBySource_Id(contact.getId())).hasSize(1);

        assertThatThrownBy(() -> update(Actor.SYSTEM, contact, Map.of("company", quote.getId().toString()), WriteOrigin.SYSTEM))
                .isInstanceOf(RecordValidationException.class);
        assertThatThrownBy(() -> update(Actor.SYSTEM, contact, Map.of("company", UUID.randomUUID().toString()), WriteOrigin.SYSTEM))
                .isInstanceOf(RecordValidationException.class);
    }

    @Test
    void eventsSayWhereTheWriteComesFrom() {
        WriteOptions quiet = new WriteOptions(null, null, null, null, WriteOrigin.WORKFLOW, false,
                WorkflowChain.from(WriteOrigin.USER).then(UUID.randomUUID(), null).then(UUID.randomUUID(), null));
        Record r = tx.execute(s -> writer.create(Actor.SYSTEM, objectTypes.findByKey("company").orElseThrow(), Map.of("name", "Eco"), quiet));
        update(Actor.SYSTEM, r, Map.of("name", "Eco 2"), quiet);
        tx.executeWithoutResult(s -> writer.delete(Actor.SYSTEM, records.findById(r.getId()).orElseThrow(), quiet));

        assertThat(published.stream(RecordCreatedEvent.class).filter(e -> e.record().getId().equals(r.getId())))
                .singleElement().matches(e -> e.origin() == WriteOrigin.WORKFLOW && !e.workflows() && e.chain().depth() == 2);
        assertThat(published.stream(RecordUpdatedEvent.class).filter(e -> e.record().getId().equals(r.getId())))
                .singleElement().matches(e -> e.origin() == WriteOrigin.WORKFLOW && !e.workflows() && e.chain().depth() == 2);
        assertThat(published.stream(RecordDeletedEvent.class).filter(e -> e.record().getId().equals(r.getId())))
                .singleElement().matches(e -> e.origin() == WriteOrigin.WORKFLOW && !e.workflows() && e.chain().depth() == 2);

        Record mine = recordsService.create(me, "company", dto(Map.of("name", "Mia")), null);
        Record keyed = recordsService.create(new Actor(UUID.randomUUID(), ActorType.APIKEY, null, me.roleIds()), "company",
                dto(Map.of("name", "Chiave")), null);
        Record assisted = recordsService.createInternal(me, "company", dto(Map.of("name", "Assistente")), null, WriteOrigin.MCP);
        Map<UUID, WriteOrigin> origins = new HashMap<>();
        published.stream(RecordCreatedEvent.class).forEach(e -> origins.put(e.record().getId(), e.origin()));
        assertThat(origins).containsEntry(mine.getId(), WriteOrigin.USER).containsEntry(keyed.getId(), WriteOrigin.API)
                .containsEntry(assisted.getId(), WriteOrigin.MCP);
    }

    @Test
    void historyReadsNewRowsAndOldOnesWithTheWholeRecord() {
        Record r = record("company", owner, "name", "Bianchi", "email", "a@b.it");
        AuditLog old = new AuditLog();
        old.setAction("update");
        old.setResource("company");
        old.setResourceId(r.getId().toString());
        old.setDiff(Map.of("before", Map.of("name", "Bianco", "email", "a@b.it"), "after", Map.of("name", "Bianchi", "email", "a@b.it")));
        audit.save(old);
        update(me, r, Map.of("email", "c@d.it", "name", "Bianchi"), WriteOrigin.USER);
        // niente di cambiato, niente riga
        update(me, r, Map.of("email", "c@d.it"), WriteOrigin.USER);

        List<HistoryEntry> entries = tx.execute(s -> history.history(me, "company", r.getId(), 0, 20)).items();
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).changes()).containsExactly(new HistoryEntry.Change("Email", "a@b.it", "c@d.it"));
        assertThat(entries.get(1).changes()).singleElement().matches(c -> c.from().equals("Bianco") && c.to().equals("Bianchi"));
    }

    @Test
    void theOwnerChangeIsWrittenInTheAudit() {
        Record r = record("company", owner, "name", "Verdi");
        User other = user();
        update(me, r, Map.of(), new WriteOptions(null, null, other.getId(), null, WriteOrigin.USER, true));
        assertThat(reload(r).getOwnerId()).isEqualTo(other.getId());
        assertThat(audit("company", r).getFirst().getDiff()).isEqualTo(Map.of(
                "before", Map.of("ownerId", owner.getId().toString()), "after", Map.of("ownerId", other.getId().toString())));
    }

    @Test
    void historySaysWhoTheOwnerWasAndIs() {
        Record r = record("company", owner, "name", "Neri");
        User other = user();
        update(me, r, Map.of(), new WriteOptions(null, null, other.getId(), null, WriteOrigin.USER, true));

        List<HistoryEntry> entries = tx.execute(s -> history.history(me, "company", r.getId(), 0, 20)).items();
        assertThat(entries.getFirst().changes())
                .containsExactly(new HistoryEntry.Change("Proprietario", owner.getName(), other.getName()));
    }
}
