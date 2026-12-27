package app.crm.modules;

import app.crm.entities.Workspace;
import app.crm.repositories.WorkspaceRepository;
import app.crm.services.today.FirstStep;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.function.Predicate;

// I due inviti di "Primi passi" a scegliere cosa serve all'azienda. Fatto quello che chiedono, spariscono
@Configuration
public class SetupSteps {

    private record Step(String key, int order, String route, WorkspaceRepository workspaces, Predicate<Workspace> open)
            implements FirstStep {

        @Override
        public boolean done() {
            return false;
        }

        @Override
        public boolean needed() {
            return workspaces.findTopByOrderByCreatedAtAsc().filter(open).isPresent();
        }

        @Override
        public boolean ownerOnly() {
            return true;
        }
    }

    // chi ha saltato la configurazione guidata
    @Bean
    FirstStep resumeSetupStep(WorkspaceRepository workspaces) {
        return new Step("setup", 5, "/onboarding", workspaces, w -> w.isNewInstallation() && w.getSetupDoneAt() == null);
    }

    // chi usava il programma da prima
    @Bean
    FirstStep simplifyMenuStep(WorkspaceRepository workspaces) {
        return new Step("simplify", 5, "/settings/modules?simplify=1", workspaces,
                w -> !w.isNewInstallation() && w.getTrade() == null);
    }
}
