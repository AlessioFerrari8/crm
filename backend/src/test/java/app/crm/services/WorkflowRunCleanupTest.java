package app.crm.services;

import app.crm.AbstractIntegrationTest;
import app.crm.entities.Workflow;
import app.crm.repositories.WorkflowRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowRunCleanupTest extends AbstractIntegrationTest {

    @Autowired private WorkflowRunCleanup cleanup;
    @Autowired private WorkflowRepository workflows;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void oldRunsAndExtraEmptyPassesGoTheQueueStays() {
        Workflow wf = new Workflow();
        wf.setName("Ogni ora");
        wf.setActive(false);
        wf.setTrigger(Map.of("type", "schedule"));
        wf = workflows.saveAndFlush(wf);
        try {
            add(wf, "SUCCESS", 91, null, 1);
            add(wf, "FAILED", 91, null, 1);
            add(wf, "PENDING", 91, null, 1);
            add(wf, "RUNNING", 91, 0, 1);
            add(wf, "SUCCESS", 89, null, 1);
            add(wf, "SUCCESS", 2, 3, 1);
            add(wf, "SUCCESS", 1, 0, WorkflowRunCleanup.KEEP_EMPTY_PASSES + 7);

            cleanup.clean(Instant.now());

            assertThat(jdbc.queryForList("""
                    SELECT status || ' ' || coalesce(matched_records::text, '-') || ' ' || count(*) FROM workflow_run
                     WHERE workflow_id = ? GROUP BY status, matched_records ORDER BY 1
                    """, String.class, wf.getId()))
                    .isEqualTo(List.of("PENDING - 1", "RUNNING 0 1", "SUCCESS - 1", "SUCCESS 0 100", "SUCCESS 3 1"));
        } finally {
            jdbc.update("DELETE FROM workflow_run WHERE workflow_id = ?", wf.getId());
            workflows.delete(wf);
        }
    }

    private void add(Workflow wf, String status, int daysAgo, Integer matched, int count) {
        jdbc.update("""
                INSERT INTO workflow_run (id, workflow_id, status, matched_records, started_at)
                SELECT gen_random_uuid(), ?, ?, ?, now() - make_interval(days => ?) - make_interval(secs => n)
                  FROM generate_series(1, ?) n
                """, wf.getId(), status, matched, daysAgo, count);
    }
}
