package app.crm.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowExecutorTest {

    @Test
    void anOrderlyStopFinishesWhatIsQueued() {
        AtomicInteger done = new AtomicInteger();
        try (var context = new AnnotationConfigApplicationContext(AsyncConfig.class)) {
            ThreadPoolTaskExecutor executor = context.getBean("workflowTaskExecutor", ThreadPoolTaskExecutor.class);
            for (int i = 0; i < 20; i++) executor.execute(() -> {
                try {
                    Thread.sleep(100);
                    done.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        assertThat(done).hasValue(20);
    }
}
