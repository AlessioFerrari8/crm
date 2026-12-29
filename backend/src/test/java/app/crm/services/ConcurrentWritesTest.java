package app.crm.services;

import app.crm.authz.AbstractAuthzTest;
import app.crm.dtos.DocumentLineDto;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.DocumentLine;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.BadRequestException;
import app.crm.security.Actor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// due scritture sullo stesso record che si incrociano: nessuna cancella quello che ha salvato l'altra
class ConcurrentWritesTest extends AbstractAuthzTest {

    @Autowired private RecordsService recordsService;
    @Autowired private RecordWriter writer;
    @Autowired private DocumentLineService lines;
    @Autowired private DocumentConversionService conversions;
    @Autowired private QuoteAcceptService acceptance;
    @Autowired private QuoteRevisionService revisions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private PlatformTransactionManager transactions;

    private User owner;

    @BeforeEach
    void people() {
        owner = user(systemRole("owner"));
    }

    // first legge il record, un'altra transazione finisce prima di lei, poi first scrive
    private void interleave(Record record, Runnable meanwhile, Consumer<Record> write) {
        TransactionTemplate other = new TransactionTemplate(transactions);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(s -> {
            Record read = records.findById(record.getId()).orElseThrow();
            other.executeWithoutResult(x -> meanwhile.run());
            write.accept(read);
        });
    }

    private void automation(Record read, Map<String, Object> patch) {
        writer.update(Actor.SYSTEM, read, patch, WriteOptions.of(WriteOrigin.WORKFLOW, null));
    }

    private void save(String type, Record record, Map<String, Object> data) {
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(new HashMap<>(data));
        recordsService.update(actor(owner), type, record.getId(), dto, null);
    }

    private Record quote(String number, String status) {
        return record("quote", owner, "number", number, "subject", "Tetto", "status", status);
    }

    private static List<DocumentLineDto> line(int price) {
        return List.of(new DocumentLineDto(DocumentLine.LineKind.values()[0], null, "Voce", BigDecimal.ONE, null,
                BigDecimal.valueOf(price), DocumentLine.DiscountType.PERCENT, null, null));
    }

    // quante delle due chiamate insieme sono riuscite
    private static int together(Callable<?> call) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        int done = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<?>> calls = new ArrayList<>();
            for (int i = 0; i < 2; i++) calls.add(pool.submit(() -> {
                start.await();
                return call.call();
            }));
            for (Future<?> f : calls) {
                try {
                    f.get();
                    done++;
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOfAny(BadRequestException.class, app.crm.exceptions.ApiException.class);
                }
            }
        }
        return done;
    }

    @Test
    void anAutomationKeepsWhatAPersonSavedMeanwhile() {
        Record c = record("company", owner, "name", "Gara", "phone", "0461 111");
        interleave(c, () -> save("company", c, Map.of("phone", "0461 222")), read -> automation(read, Map.of("notes", "visto")));
        assertThat(reload(c).getData()).containsEntry("notes", "visto").containsEntry("phone", "0461 222");
    }

    @Test
    void aRecordDeletedMeanwhileStaysInTheBin() {
        Record c = record("company", owner, "name", "Gara due");
        assertThatThrownBy(() -> interleave(c, () -> recordsService.remove(actor(owner), "company", c.getId(), null),
                read -> automation(read, Map.of("notes", "visto")))).isInstanceOf(ApiException.class);
        assertThat(reload(c).isDeleted()).isTrue();
    }

    @Test
    void deletingTwiceLeavesOneLogRow() {
        Record c = record("company", owner, "name", "Gara tre");
        interleave(c, () -> recordsService.remove(actor(owner), "company", c.getId(), null),
                read -> writer.delete(actor(owner), read, WriteOptions.of(WriteOrigin.USER, null)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'delete' AND resource_id = ?",
                Integer.class, c.getId().toString())).isEqualTo(1);
    }

    @Test
    void aSellerSavingDoesNotCancelTheAcceptance() {
        Record q = quote("AC-1", "sent");
        interleave(q, () -> acceptance.accept(Actor.SYSTEM, records.findById(q.getId()).orElseThrow(), null, "1.1.1.1"),
                read -> save("quote", q, Map.of("notes", "richiamare")));
        assertThat(reload(q).getStatus()).isEqualTo("accepted");
        assertThat(reload(q).getData()).containsEntry("notes", "richiamare").containsKey("acceptedAt");
    }

    // le righe lette prima non riportano la testata com'era, e i totali restano
    @Test
    void headAndLinesSavedTogetherBothStay() {
        Record q = quote("RT-1", "draft");
        interleave(q, () -> lines.replaceAll(actor(owner), q.getId(), line(150)), read -> automation(read, Map.of("notes", "visto")));
        assertThat(reload(q).getData()).containsEntry("notes", "visto");
        assertThat(new BigDecimal(reload(q).getData().get("subtotal").toString())).isEqualByComparingTo("150");
    }

    @Test
    void aQuoteAcceptedTwiceTogetherIsAcceptedOnce() throws Exception {
        for (int i = 0; i < 10; i++) {
            Record q = quote("DD-" + i, "sent");
            together(() -> tx.execute(s -> {
                acceptance.accept(Actor.SYSTEM, records.findById(q.getId()).orElseThrow(), null, "1.1.1.1");
                return null;
            }));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'update' AND resource_id = ?",
                    Integer.class, q.getId().toString())).isEqualTo(1);
        }
    }

    @Test
    void aQuoteConvertedTwiceTogetherBecomesOneOrder() throws Exception {
        for (int i = 0; i < 10; i++) {
            Record q = quote("DC-" + i, "sent");
            assertThat(together(() -> conversions.quoteToOrder(actor(owner), q.getId()))).isEqualTo(1);
        }
    }

    @Test
    void anAutomationCannotReopenAReplacedQuote() {
        Record q = quote("SU-1", "sent");
        revisions.revise(actor(owner), q.getId());
        assertThatThrownBy(() -> tx.executeWithoutResult(s ->
                automation(records.findById(q.getId()).orElseThrow(), Map.of("status", "rejected"))))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("QUOTE_SUPERSEDED"));
        assertThat(reload(q).getStatus()).isEqualTo("superseded");
    }
}
