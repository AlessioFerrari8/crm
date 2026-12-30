package app.crm.controllers;

    import app.crm.entities.Record;
    import app.crm.security.Actor;
    import app.crm.security.CurrentActor;
    import app.crm.services.DocumentConversionService;
    import lombok.RequiredArgsConstructor;
    import org.springframework.http.ResponseEntity;
    import org.springframework.web.bind.annotation.GetMapping;
    import org.springframework.web.bind.annotation.PathVariable;
    import org.springframework.web.bind.annotation.PostMapping;
    import org.springframework.web.bind.annotation.RequestMapping;
    import org.springframework.web.bind.annotation.RestController;

    import java.util.UUID;

// stessa collocazione di QuoteRevisionController: convertire è un azione su un record
@RestController
@RequestMapping("/api/records")
@RequiredArgsConstructor
public class DocumentConversionController {

    private final DocumentConversionService documentConversionService;

    @GetMapping("/quote/{id}/order")
    public DocumentConversionService.ConvertedOrder order(@CurrentActor Actor actor, @PathVariable UUID id) {
        return documentConversionService.orderOf(actor, id);
    }

    @PostMapping("/quote/{id}/convert-to-order")
    public ResponseEntity<Record> convert(@CurrentActor Actor actor, @PathVariable UUID id) {
        return ResponseEntity.ok(documentConversionService.quoteToOrder(actor, id));
    }
}