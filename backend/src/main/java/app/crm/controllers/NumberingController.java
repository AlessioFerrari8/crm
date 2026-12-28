package app.crm.controllers;

import app.crm.dtos.NumberingView;
import app.crm.entities.ObjectType;
import app.crm.exceptions.ApiException;
import app.crm.modules.ModuleService;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.security.Actor;
import app.crm.security.CurrentActor;
import app.crm.security.PermAction;
import app.crm.security.RequirePerm;
import app.crm.services.DocumentNumberService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

// da che numero partono i documenti di quest'anno
@RestController
@RequestMapping("/api/numbering")
@RequiredArgsConstructor
public class NumberingController {

    private final DocumentNumberService numbers;
    private final ObjectTypeRepository objectTypes;
    private final ModuleService moduleService;

    public record NextNumber(@NotNull Long next) {
    }

    @GetMapping
    @RequirePerm(resource = NumberingPermission.RESOURCE, action = PermAction.READ)
    public List<NumberingView> list() {
        return objectTypes.findAllByOrderBySortOrderAscKeyAsc().stream()
                .filter(t -> t.getNumberingField() != null && moduleService.isTypeEnabled(t.getKey()))
                .map(numbers::view)
                .toList();
    }

    @PutMapping("/{type}")
    @RequirePerm(resource = NumberingPermission.RESOURCE, action = PermAction.WRITE)
    public NumberingView startFrom(@CurrentActor Actor actor, @PathVariable String type,
                                   @Valid @RequestBody NextNumber body, HttpServletRequest request) {
        ObjectType numbered = objectTypes.findByKey(type).filter(t -> t.getNumberingField() != null)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NUMBERING_NOT_FOUND", Map.of("type", type)));
        moduleService.assertTypeEnabled(type);
        return numbers.startFrom(actor, numbered, body.next(), request.getRemoteAddr());
    }
}
