package app.crm.services.today;

import app.crm.modules.ModuleService;
import app.crm.repositories.InviteRepository;
import app.crm.repositories.UserRepository;
import app.crm.repositories.WorkspaceRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.function.BooleanSupplier;

// I quattro passi di un'installazione nuova
@Configuration
public class FirstSteps {

    private record Step(String key, int order, String route, BooleanSupplier check, BooleanSupplier usable)
            implements FirstStep {

        Step(String key, int order, String route, BooleanSupplier check) {
            this(key, order, route, check, () -> true);
        }

        @Override
        public boolean done() {
            return check.getAsBoolean();
        }

        @Override
        public boolean needed() {
            return usable.getAsBoolean();
        }
    }

    @Bean
    FirstStep companyDataStep(WorkspaceRepository workspaces) {
        return new Step("company", 10, "/settings/company", () -> workspaces.findTopByOrderByCreatedAtAsc()
                .map(w -> w.getVatNumber() != null && !w.getVatNumber().isBlank())
                .orElse(false));
    }

    @Bean
    FirstStep firstCustomerStep(JdbcTemplate jdbc) {
        return new Step("customer", 20, "/o/contact?new=1", () -> exists(jdbc, "company") || exists(jdbc, "contact"));
    }

    @Bean
    FirstStep firstQuoteStep(JdbcTemplate jdbc, ModuleService moduleService) {
        return new Step("quote", 30, "/o/quote?new=1", () -> exists(jdbc, "quote"),
                () -> moduleService.isTypeEnabled("quote"));
    }

    @Bean
    FirstStep inviteStep(UserRepository users, InviteRepository invites) {
        return new Step("colleague", 40, "/settings/users", () -> users.count() > 1 || invites.count() > 0);
    }

    private static boolean exists(JdbcTemplate jdbc, String type) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM record r "
                + "JOIN object_type t ON t.id = r.object_type_id WHERE t.key = ? AND r.is_deleted = false)",
                Boolean.class, type));
    }
}
