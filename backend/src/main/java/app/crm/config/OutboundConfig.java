package app.crm.config;

import app.crm.services.OutboundGate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Fallback;

@Configuration
public class OutboundConfig {

    @Bean
    @Fallback
    public OutboundGate openGate() {
        return () -> true;
    }
}
