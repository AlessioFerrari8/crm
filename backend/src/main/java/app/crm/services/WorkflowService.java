package app.crm.services;

import app.crm.dtos.CreateWorkflowDto;
import app.crm.dtos.RunQueuedResponse;
import app.crm.dtos.UpdateWorkflowDto;
import app.crm.dtos.WorkflowDetailResponse;
import app.crm.entities.Workflow;
import app.crm.entities.WorkflowCron;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.NotFoundException;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.WorkflowRepository;
import app.crm.repositories.WorkflowRunRepository;
import app.crm.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// Porting di WorkflowsService (workflows.module.ts).
@Service
@RequiredArgsConstructor
public class WorkflowService {

    private final WorkflowRepository workflowRepository;
    private final WorkflowRunRepository workflowRunRepository;
    private final WorkflowEngine workflowEngine;
    private final RecordAccessService recordAccess;
    private final WorkflowRunViews runViews;
    private final Messages messages;
    private final RequestLanguage language;

    public List<Workflow> list() {
        List<Workflow> all = workflowRepository.findAllByOrderByCreatedAtDesc();
        all.forEach(this::explain);
        return all;
    }

    public WorkflowDetailResponse get(UUID id) {
        Workflow wf = workflowOrThrow(id);
        explain(wf);
        return new WorkflowDetailResponse(wf, workflowRunRepository.findTop20ByWorkflow_IdOrderByStartedAtDesc(id).stream()
                .map(runViews::view).toList());
    }

    @Transactional
    public Workflow create(CreateWorkflowDto dto) {
        requireValidSchedule(dto.getTrigger());
        Workflow wf = new Workflow();
        wf.setName(dto.getName());
        wf.setDescription(dto.getDescription());
        wf.setTrigger(dto.getTrigger());
        wf.setConditions(dto.getConditions());
        wf.setActions(dto.getActions() != null ? dto.getActions() : List.of());
        wf.setGraph(dto.getGraph());
        wf.setActive(dto.getIsActive() == null || dto.getIsActive());
        workflowRepository.save(wf);
        return wf;
    }

    @Transactional
    public Workflow update(UUID id, UpdateWorkflowDto dto) {
        Workflow wf = workflowOrThrow(id);
        if (dto.getTrigger() != null) requireValidSchedule(dto.getTrigger());
        if (dto.getName() != null) wf.setName(dto.getName());
        if (dto.getDescription() != null) wf.setDescription(dto.getDescription());
        if (dto.getTrigger() != null) wf.setTrigger(dto.getTrigger());
        if (dto.getConditions() != null) wf.setConditions(dto.getConditions());
        if (dto.getActions() != null) wf.setActions(dto.getActions());
        if (dto.getGraph() != null) wf.setGraph(dto.getGraph());
        if (dto.getIsActive() != null) wf.setActive(dto.getIsActive());
        if (wf.isActive()) wf.setOffCode(null);
        workflowRepository.save(wf);
        explain(wf);
        return wf;
    }

    @Transactional
    public void remove(UUID id) {
        Workflow wf = workflowOrThrow(id);
        workflowRepository.delete(wf);
    }

    // il workflow scrive sul record con i permessi del CRM: chi lo avvia deve poterlo modificare anche da solo
    public RunQueuedResponse run(Actor actor, UUID id, UUID recordId) {
        if (recordId != null) recordAccess.assertWritable(actor, recordId);
        workflowEngine.runManual(id, recordId);
        return new RunQueuedResponse(true);
    }

    private void explain(Workflow wf) {
        wf.setOffNotice(wf.isActive() || wf.getOffCode() == null ? null
                : messages.text(wf.getOffCode(), Map.of(), language.current()));
    }

    private Workflow workflowOrThrow(UUID id) {
        return workflowRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Workflow non trovato"));
    }

    // l'orario scritto dall'editor o da un programma: assente o impossibile da leggere non si salva
    private static void requireValidSchedule(Map<String, Object> trigger) {
        if (trigger == null || !"schedule".equals(trigger.get("type"))) return;
        Object cron = trigger.get("cron");
        if (cron == null || cron.toString().isBlank()) throw invalidCron();
        try {
            WorkflowCron.parse(trigger);
        } catch (IllegalArgumentException e) {
            throw invalidCron();
        }
    }

    private static ApiException invalidCron() {
        return new ApiException(HttpStatus.BAD_REQUEST, "WORKFLOW_CRON_INVALID");
    }
}
