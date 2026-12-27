package app.crm.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

// magari passare direttamente a redis
@Configuration
public class AsyncConfig {
    // permetto di eseguire più operazioni pesanti insieme in maniera asincrona
    // l'idea è quella di sostituire un redis, salvando in ram
    @Bean(name = "workflowTaskExecutor")
    public ThreadPoolTaskExecutor workflowTaskExecutor(
            // 2 thread base, massimo di coda 100, mentre thread extra, 8
            @Value("${app.workflow.executor.core-pool-size:2}") int corePoolSize,
            @Value("${app.workflow.executor.max-pool-size:8}") int maxPoolSize,
            @Value("${app.workflow.executor.queue-capacity:100}") int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        // coda piena: lavora chi stava consegnando, invece di perdere il lavoro
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setThreadNamePrefix("workflow-");
        executor.setDaemon(true);
        executor.initialize();
        return executor;
    }

    // la posta in arrivo, una casella alla volta: un server lento non deve tenere fermo lo scheduler
    @Bean(name = "mailTaskExecutor")
    public ThreadPoolTaskExecutor mailTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("mail-");
        executor.setDaemon(true);
        return executor;
    }
}
