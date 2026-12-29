package app.crm.services;

import app.crm.dtos.ObjectTypeView;
import app.crm.dtos.WorkflowRunView;
import app.crm.entities.WorkflowRun;
import app.crm.entities.WorkflowRunStatus;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.ObjectTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// calcolato leggendo, dai passi salvati: vale anche per le esecuzioni di prima
@Component
@RequiredArgsConstructor
public class WorkflowRunViews {

    // nodi del grafo che non fanno niente da soli
    private static final Set<String> CONTROL = Set.of("condition", "loop", "delay");

    private final ObjectTypeRepository objectTypeRepository;
    private final Messages messages;
    private final RequestLanguage language;

    public WorkflowRunView view(WorkflowRun run) {
        List<Map<?, ?>> skipped = run.getStatus() == WorkflowRunStatus.SUCCESS ? allSkipped(run) : List.of();
        Set<String> reasons = new LinkedHashSet<>();
        String type = null;
        for (Map<?, ?> result : skipped) {
            Map<String, Object> params = new HashMap<>();
            if (result.get("params") instanceof Map<?, ?> saved) saved.forEach((k, v) -> params.put(String.valueOf(k), v));
            if (result.get("typeKey") instanceof String key) {
                type = objectTypeRepository.findByKey(key).map(t -> ObjectTypeView.label(t, language.current())).orElse(key);
                params.put("type", type);
            }
            if (result.get("code") instanceof String code) reasons.add(messages.text(code, params, language.current()));
            // i passi salvati prima dei codici: la frase com'è, o niente
            else if (result.get("skipped") instanceof String text) reasons.add(text);
            else reasons.add(messages.text("WORKFLOW_SKIPPED", Map.of(), language.current()));
        }
        return WorkflowRunView.of(run, reasons.isEmpty() ? null : String.join(" ", reasons), type);
    }

    // i risultati delle azioni se sono state saltate tutte, altrimenti niente
    private static List<Map<?, ?>> allSkipped(WorkflowRun run) {
        if (run.getSteps() == null) return List.of();
        long records = run.getSteps().stream().filter(s -> s.containsKey("recordId")).count();
        // un giro a orario tiene il dettaglio solo dei primi: degli altri non si sa
        if (records > 0 && run.getMatchedRecords() != null && run.getMatchedRecords() > records) return List.of();
        List<Map<?, ?>> results = new ArrayList<>();
        return collect(run.getSteps(), results) ? results : List.of();
    }

    private static boolean collect(List<?> steps, List<Map<?, ?>> results) {
        for (Object item : steps) {
            if (!(item instanceof Map<?, ?> step)) continue;
            if (step.get("steps") instanceof List<?> inner) {
                if (!collect(inner, results)) return false;
            } else if (!CONTROL.contains(String.valueOf(step.get("type")))) {
                if (!(step.get("result") instanceof Map<?, ?> result) || !result.containsKey("skipped")) return false;
                results.add(result);
            }
        }
        return true;
    }
}
