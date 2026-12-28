package app.crm.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

// chi usava già il programma si ritrova tutto acceso e la configurazione guidata già fatta: spegnere lo decide lui
@Component
public class KeepModulesOn implements DataMigration {

    private static final List<String> MODULES = List.of("base", "contacts", "leads", "quotes", "contracts", "marketing", "tasks",
            "projects", "service", "support", "stock", "invoices", "payments", "accounting",
            "suppliers", "channel_phone", "channel_meetings", "channel_email", "channel_whatsapp", "cards_sync", "documents",
            "reports", "agents");

    @Override
    public String key() {
        return "keep-modules-on";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 130;
    }

    @Override
    public void run(JdbcTemplate jdbc, InstallationState state) {
        if (!state.existing()) return;
        MODULES.forEach(key -> jdbc.update("INSERT INTO module (key, enabled, source, updated_at) "
                + "VALUES (?, true, 'builtin', now()) ON CONFLICT (key) DO NOTHING", key));
        jdbc.update("UPDATE workspace SET setup_done_at = now() WHERE setup_done_at IS NULL");
    }
}
