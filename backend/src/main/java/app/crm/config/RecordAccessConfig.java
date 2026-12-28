package app.crm.config;

import app.crm.services.RecordAccessPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

// I tipi del programma che si assegnano a una persona. In un tipo creato dall'utente un campo utente può voler dire
// qualunque cosa: lì non dà accesso
@Configuration
public class RecordAccessConfig {

    private record Assignee(String objectKey) implements RecordAccessPolicy {

        @Override
        public List<String> userFields() {
            return List.of("assignee");
        }
    }

    @Bean
    RecordAccessPolicy taskAccess() {
        return new Assignee("task");
    }

    @Bean
    RecordAccessPolicy projectTaskAccess() {
        return new Assignee("project_task");
    }

    @Bean
    RecordAccessPolicy calendarEventAccess() {
        return new Assignee("calendar_event");
    }

    @Bean
    RecordAccessPolicy ticketAccess() {
        return new Assignee("ticket");
    }

    @Bean
    RecordAccessPolicy visitReportAccess() {
        return new Assignee("visit_report");
    }
}
