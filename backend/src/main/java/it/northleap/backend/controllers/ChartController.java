package it.northleap.backend.controllers;

import it.northleap.backend.dtos.ChartRunResponse;
import it.northleap.backend.dtos.CreateChartDto;
import it.northleap.backend.entities.Chart;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.CurrentActor;
import it.northleap.backend.security.PermAction;
import it.northleap.backend.security.RequirePerm;
import it.northleap.backend.services.ChartService;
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
