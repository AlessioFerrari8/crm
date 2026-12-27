package app.crm.controllers;

import app.crm.entities.Tag;
import app.crm.exceptions.BadRequestException;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.services.TagService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/records")
@RequiredArgsConstructor
public class RecordTagController {

    private final TagService tagService;
    private static final int MAX_IDS = 500;

    @GetMapping("/{recordId}/tags")
    public ResponseEntity<List<Tag>> list(@CurrentActor Actor actor, @PathVariable UUID recordId) {
        return ResponseEntity.ok(tagService.ofRecord(actor, recordId));
    }

    // metto put invece che post sull'attach, essendo idempotente
    @PutMapping("/{recordId}/tags/{tagId}")
    public ResponseEntity<Void> attach(@CurrentActor Actor actor, @PathVariable UUID recordId, @PathVariable UUID tagId) {
        tagService.attach(actor, recordId, tagId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{recordId}/tags/{tagId}")
    public ResponseEntity<Void> detach(@CurrentActor Actor actor, @PathVariable UUID recordId, @PathVariable UUID tagId) {
        tagService.detach(actor, recordId, tagId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tags")
    public ResponseEntity<Map<UUID, List<Tag>>> ofRecords(@CurrentActor Actor actor, @RequestParam List<UUID> ids) {
        if (ids.size() > MAX_IDS) {
            throw new BadRequestException("Too many ids: max " + MAX_IDS);
        }
        return ResponseEntity.ok(tagService.ofRecords(actor, ids));
    }
}
