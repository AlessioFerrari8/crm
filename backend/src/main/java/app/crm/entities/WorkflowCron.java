package app.crm.entities;

import org.springframework.scheduling.support.CronExpression;

import java.util.Map;

// l'orario di un'automazione, letto allo stesso modo da chi la fa partire e da chi dice all'utente che è scritto male
public final class WorkflowCron {

    // senza cron: una volta al giorno, all'ora di quelli di serie
    private static final String DAILY = "0 0 7 * * *";

    private WorkflowCron() { }

    // lancia IllegalArgumentException se non si capisce
    public static CronExpression parse(Map<String, Object> trigger) {
        Object raw = trigger.get("cron");
        String text = raw == null ? "" : raw.toString().trim();
        if (text.isEmpty()) return CronExpression.parse(DAILY);
        // l'editor scrive cinque campi, Spring vuole davanti anche i secondi
        return CronExpression.parse(text.split("\\s+").length == 5 ? "0 " + text : text);
    }
}
