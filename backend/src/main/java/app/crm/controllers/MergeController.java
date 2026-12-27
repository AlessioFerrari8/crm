package app.crm.controllers;

import app.crm.dtos.DuplicateCandidateDto;
import app.crm.dtos.MergeDto;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.services.DuplicateFinderService;
import app.crm.services.MergeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import app.crm.entities.Record;


import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/records")
@RequiredArgsConstructor
public class MergeController {

    private final MergeService mergeService;
    private final DuplicateFinderService duplicateFinderService;

    // candidati duplicati di un modulo, ordinati per somiglianza decrescente
    @GetMapping("/duplicates/{objectKey}")
    public ResponseEntity<List<DuplicateCandidateDto>> duplicates(
            @CurrentActor Actor actor,
            @PathVariable String objectKey,
            @RequestParam(defaultValue = "0.6") double threshold) {
        return ResponseEntity.ok(duplicateFinderService.find(actor, objectKey, threshold));
    }

    @PostMapping("/{winnerId}/merge/{loserId}")
    public ResponseEntity<Record> merge(@CurrentActor Actor actor,
                                        @PathVariable UUID winnerId,
                                        @PathVariable UUID loserId,
                                        @RequestBody MergeDto dto) {
        return ResponseEntity.ok(mergeService.merge(actor, winnerId, loserId, dto.fieldsFromLoser()));
    }
}
