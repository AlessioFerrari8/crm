package app.crm.controllers;

import app.crm.dtos.ChartRunResponse;
import app.crm.dtos.CreateChartDto;
import app.crm.entities.Chart;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.security.PermAction;
import app.crm.security.RequirePerm;
import app.crm.services.ChartService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// Porting di ChartsController (charts.module.ts).
@RestController
@RequestMapping("/api/charts")
@RequiredArgsConstructor
public class ChartController {

    private final ChartService chartService;

    @GetMapping
    @RequirePerm(resource = "chart", action = PermAction.READ)
    public ResponseEntity<List<Chart>> list(@CurrentActor Actor actor) {
        return ResponseEntity.ok(chartService.list(actor));
    }

    @GetMapping("/{id}/run")
    @RequirePerm(resource = "chart", action = PermAction.READ)
    public ResponseEntity<ChartRunResponse> run(@CurrentActor Actor actor, @PathVariable UUID id) {
        return ResponseEntity.ok(chartService.run(actor, id));
    }

    @PostMapping
    @RequirePerm(resource = "chart", action = PermAction.WRITE)
    public ResponseEntity<Chart> create(@CurrentActor Actor actor, @Valid @RequestBody CreateChartDto dto) {
        return ResponseEntity.ok(chartService.create(actor, dto));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(resource = "chart", action = PermAction.WRITE)
    public ResponseEntity<Void> remove(@PathVariable UUID id) {
        chartService.remove(id);
        return ResponseEntity.noContent().build();
    }
}
