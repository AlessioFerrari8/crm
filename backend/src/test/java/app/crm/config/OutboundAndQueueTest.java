package app.crm.config;

import app.crm.services.EmailService;
import app.crm.services.MailTransport;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboundAndQueueTest {

    @Test
    void aFullWorkflowQueueLosesNothing() {
        ThreadPoolTaskExecutor executor = new AsyncConfig().workflowTaskExecutor(1, 1, 1);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        AtomicInteger done = new AtomicInteger();
        for (int i = 0; i < 50; i++) executor.execute(done::incrementAndGet);
        executor.shutdown();
        assertEquals(50, done.get());
    }

    @Test
    void noMailLeavesWhileOutgoingCommunicationIsPaused() {
        MailTransport transport = mock(MailTransport.class);
        when(transport.name()).thenReturn("smtp");
        when(transport.isConfigured()).thenReturn(true);
        AtomicBoolean open = new AtomicBoolean(true);
        EmailService mail = new EmailService(List.of(transport), open::get);
        ReflectionTestUtils.setField(mail, "provider", "smtp");
        assertTrue(mail.isConfigured());

        open.set(false);
        assertFalse(mail.isConfigured());
        assertFalse(mail.send("a@example.test", "Oggetto", "<p>Testo</p>"));
        verify(transport, never()).send(any(), any(), any(), any());
    }
}
