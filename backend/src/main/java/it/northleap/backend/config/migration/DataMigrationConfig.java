package it.northleap.backend.config.migration;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

// i seeder stanno fra 1 e 7, gli indici a 100
@Configuration
public class DataMigrationConfig {

    @Bean
    @Order(0)
    public ApplicationRunner migrationsBeforeSeed(DataMigrationRunner runner) {
        return args -> runner.run(Phase.BEFORE_SEED);
    }

    @Bean
    @Order(50)
    public ApplicationRunner migrationsAfterSeed(DataMigrationRunner runner) {
        return args -> runner.run(Phase.AFTER_SEED);
    }
}
