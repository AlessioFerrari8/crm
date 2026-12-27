package app.crm.services;

import app.crm.config.StartupGate;
import app.crm.entities.Workflow;
import app.crm.modules.ModuleService;
import app.crm.repositories.WorkflowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// un giro al minuto sui workflow con trigger "schedule": parte solo chi ha una scadenza del suo cron non ancora servita.
// Le scadenze perse a server spento valgono una volta sola, tutte insieme
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkflowScheduler {

    // senza cron: una volta al giorno, all'ora di quelli di serie
    private static final String DAILY = "0 0 7 * * *";

    private final WorkflowRepository workflowRepository;
    private final WorkflowEngine workflowEngine;
    private final StartupGate startupGate;
    private final ModuleService moduleService;

    // cron sbagliati già scritti nel log: senza, una riga al minuto per sempre
    private final Set<String> reported = ConcurrentHashMap.newKeySet();

    @Value("${app.timezone:Europe/Rome}")
    private String timezone;

    @Scheduled(cron = "0 * * * * *")
    public void handle() {
        if (!startupGate.isReady()) return;
        runDue(Instant.now());
    }

    void runDue(Instant now) {
        for (Workflow wf : workflowRepository.findByIsActiveTrue()) {
            if (wf.getTrigger() == null || !"schedule".equals(wf.getTrigger().get("type"))) continue;
            try {
                Instant due = nextRun(wf);
                if (due == null || due.isAfter(now)) continue;
                // segnato prima di partire: se si rompe a metà non ricomincia da capo ogni minuto
                if (workflowRepository.claimRun(wf.getId(), due, now) == 1 && !isOff(wf)) workflowEngine.runScheduled(wf);
            } catch (RuntimeException e) {
                // uno rotto non ferma gli altri
                log.warn("Scheduled workflow {} failed", wf.getId(), e);
            }
        }
    }

    // il giro di un tipo spento si salta: segnato, così riaccendendolo non parte quello vecchio
    private boolean isOff(Workflow wf) {
        Object objectKey = wf.getTrigger().get("objectKey");
        return objectKey != null && !moduleService.isTypeEnabled(objectKey.toString());
    }

    // la prima scadenza dopo l'ultimo giro. Anche dopo l'ultima modifica: riacceso, o con un orario nuovo, un workflow
    // aspetta il suo turno invece di recuperare quello di ieri
    private Instant nextRun(Workflow wf) {
        CronExpression cron = cronOf(wf);
        Instant from = latest(latest(wf.getCreatedAt(), wf.getUpdatedAt()), wf.getLastRunAt());
        if (cron == null || from == null) return null;
        ZonedDateTime next = cron.next(from.atZone(ZoneId.of(timezone)));
        return next == null ? null : next.toInstant();
    }

    private CronExpression cronOf(Workflow wf) {
        Object raw = wf.getTrigger().get("cron");
        String text = raw == null ? "" : raw.toString().trim();
        if (text.isEmpty()) return CronExpression.parse(DAILY);
        try {
            // l'editor scrive cinque campi, Spring vuole davanti anche i secondi
            return CronExpression.parse(text.split("\\s+").length == 5 ? "0 " + text : text);
        } catch (IllegalArgumentException e) {
            UUID id = wf.getId();
            if (reported.add(id + " " + text)) log.warn("Workflow {} skipped, invalid cron '{}': {}", id, text, e.getMessage());
            return null;
        }
    }

    private static Instant latest(Instant a, Instant b) {
        if (a == null || b == null) return a == null ? b : a;
        return a.isAfter(b) ? a : b;
    }
}
