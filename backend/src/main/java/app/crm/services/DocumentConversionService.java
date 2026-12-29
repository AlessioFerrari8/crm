package app.crm.services;

import org.springframework.http.HttpStatus;
import app.crm.exceptions.ApiException;
import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.exceptions.BadRequestException;
import app.crm.exceptions.NotFoundException;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.PermAction;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DocumentConversionService {

    private final RecordRepository recordRepository;
    private final ObjectTypeRepository objectTypeRepository;
    private final DocumentLineService documentLineService;
    private final RecordWriter recordWriter;
    private final RecordAccessService recordAccess;
    private final RecordQueryService recordQueryService;

    // i campi che si travasano dal preventivo all'ordine
    private static final List<String> CARRIED = List.of(
            "subject", "company", "contact", "paymentMethod", "billingAddress", "shippingAddress",
            "discountTotal", "shippingCost"
    );

    @Transactional
    public Record quoteToOrder(Actor actor, UUID quoteId) {
        // l'ordine copia cliente, righe e importi: chi converte deve poter leggere il preventivo
        Record quote = recordAccess.assertReadable(actor, quoteId);

        if (!"quote".equals(quote.getObjectType().getKey())) {
            throw new BadRequestException("Not a quote");
        }
        recordWriter.lock(List.of(quote));

        if (DocumentLockGuard.SUPERSEDED.equals(quote.getStatus())) {
            throw new BadRequestException("Preventivo superato da una revisione: converti quella", "QUOTE_SUPERSEDED");
        }

        PermScope scope = recordAccess.authorize(actor, "sales_order", PermAction.WRITE);

        ObjectType orderType = objectTypeRepository.findByKey("sales_order")
                .orElseThrow(() -> new NotFoundException("Object type not found: sales_order"));

        // idempotenza lato utente, il secondo click non deve creare un secondo ordine
        recordQueryService.findIdByFieldValue(orderType.getId(), "quote", quoteId.toString())
                .ifPresent(existing -> { throw new ApiException(HttpStatus.BAD_REQUEST, "QUOTE_ALREADY_CONVERTED"); });

        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, Object> quoteData = quote.getData() != null ? quote.getData() : Map.of();

        Set<String> relations = orderType.getFields().stream()
                .filter(f -> f.getType() == FieldType.RELATION).map(FieldDef::getKey).collect(Collectors.toSet());
        CARRIED.forEach(key -> {
            Object value = quoteData.get(key);
            // un contatto finito nel cestino non si collega più, ma non deve impedire la conversione
            if (value != null && (!relations.contains(key) || exists(value))) data.put(key, value);
        });

        data.put("quote", quote.getId().toString()); // link della conversione
        data.put("orderDate", LocalDate.now().toString());

        // l'ordine resta a chi segue il preventivo, chiunque lo converta. Tranne chi vede solo i propri, che non lo
        // potrebbe aprire: null = chi scrive
        UUID ownerId = scope == PermScope.OWN ? null : quote.getOwnerId();
        Record order = recordWriter.create(actor, orderType, data,
                new WriteOptions(null, "created", ownerId, null, WriteOrigin.SYSTEM, true));

        // le righe si copiano identiche: è il senso della conversione
        documentLineService.copyLines(actor, quote.getId(), order.getId());

        return order;
    }

    // l'ordine nato dal preventivo. converted vale anche quando chi guarda l'ordine non lo può leggere: l'id allora manca
    public record ConvertedOrder(boolean converted, UUID id) { }

    @Transactional(readOnly = true)
    public ConvertedOrder orderOf(Actor actor, UUID quoteId) {
        recordAccess.assertReadable(actor, quoteId);
        Optional<Record> order = objectTypeRepository.findByKey("sales_order")
                .flatMap(type -> recordQueryService.findIdByFieldValue(type.getId(), "quote", quoteId.toString()))
                .flatMap(recordRepository::findById);
        return new ConvertedOrder(order.isPresent(), order.filter(recordAccess.readable(actor)).map(Record::getId).orElse(null));
    }

    private boolean exists(Object id) {
        try {
            return recordRepository.findByIdAndIsDeletedFalse(UUID.fromString(id.toString())).isPresent();
        } catch (IllegalArgumentException e) {
            return false; // importato male: un nome al posto dell'id
        }
    }

}
