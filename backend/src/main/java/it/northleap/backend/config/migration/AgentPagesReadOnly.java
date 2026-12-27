package it.northleap.backend.config.migration;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// modelli di stampa, pagine e tipi li cambia dal manager in su: l'agente nasceva con la scrittura. Solo se la riga è
// ancora quella di partenza, e una volta sola: chi dopo gliela ridà se la tiene
@Component
public class AgentPagesReadOnly implements DataMigration {

    @Override
    public String key() {
        return "agent-pages-read-only";
    }

    @Override
    public Phase phase() {
        return Phase.BEFORE_SEED;
    }

    @Override
    public int order() {
        return 110;
    }

    @Override
    public void run(JdbcTemplate jdbc) {
        jdbc.update("""
                UPDATE permission p SET can_write = false FROM role r
                WHERE r.id = p.role_id AND r.key = 'agent' AND p.resource = 'page'
                  AND p.can_read AND p.can_write AND NOT p.can_execute AND p.scope = 'ALL'
                """);
    }
}
