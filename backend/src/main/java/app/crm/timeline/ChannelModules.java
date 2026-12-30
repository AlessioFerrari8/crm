package app.crm.timeline;

import app.crm.modules.ModuleReady;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// i modi di sentire un cliente che si scrivono nella cronologia: i loro moduli si possono accendere e spegnere
@Configuration
class ChannelModules {

    @Bean
    ModuleReady phoneReady() {
        return new ModuleReady("channel_phone");
    }

    @Bean
    ModuleReady meetingsReady() {
        return new ModuleReady("channel_meetings");
    }

    @Bean
    ModuleReady whatsappReady() {
        return new ModuleReady("channel_whatsapp");
    }

    // il modulo di quello che si sta scrivendo, null se non ne ha uno
    static String of(String kind, String channel) {
        return switch (kind) {
            case "call" -> "channel_phone";
            case ActivityService.MEETING -> "channel_meetings";
            case "chat" -> "whatsapp".equals(channel) ? "channel_whatsapp" : null;
            default -> null;
        };
    }
}
