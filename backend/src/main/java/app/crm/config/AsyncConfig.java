package app.crm.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// magari passare direttamente a redis
@Configuration
public class AsyncConfig {
    // permetto di eseguire più operazioni pesanti insieme in maniera asincrona
    // l'idea è quella di sostituire un redis, salvando in ram
    @Bean(name = "workflowTaskExecutor")
    public ThreadPoolTaskExecutor workflowTaskExecutor(
            @Value("${app.workflow.executor.core-pool-size:4}") int corePoolSize) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(corePoolSize);
        // la coda non ha limite: tiene solo gli id di esecuzioni già scritte. Chi salva non deve mai mettersi a lavorarle, con
        // la sua connessione ancora in mano. Chi si ferma finisce quello che può, il resto riparte all'avvio
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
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
