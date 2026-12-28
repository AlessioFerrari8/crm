package app.crm.services;

import app.crm.dtos.DocumentLineDto;
import app.crm.dtos.DocumentTotals;
import app.crm.entities.DocumentLine;
import app.crm.entities.Record;
import app.crm.exceptions.BadRequestException;
import app.crm.repositories.DocumentLineRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;


// le righe si salvano sempre tutte insieme (replaceAll), mai una per volta: i totali del documento
// dipendono da tutte e un salvataggio parziale lascerebbe testata e righe disallineate anche
// se per un solo istante
@Service
@RequiredArgsConstructor
public class DocumentLineService {

    // gli unici tipi che hanno righe: su un altro record writeTotals scriverebbe un totale in un campo qualsiasi
    private static final Set<String> DOCUMENTS = Set.of("quote", "sales_order", "delivery_note", "invoice");

    private final DocumentLineRepository documentLineRepository;
    private final RecordRepository recordRepository;
    private final RecordWriter recordWriter;
    private final DocumentLineCalculator documentLineCalculator;
    private final RecordAccessService recordAccess;
    private final DocumentTotalService documentTotalService;
    private final DocumentLockGuard documentLockGuard;

    public List<DocumentLine> list(Actor actor, UUID documentId) {
        recordAccess.assertReadable(actor, documentId);
        return documentLineRepository.findByDocumentIdOrderByLineNo(documentId);
    }


    @Transactional
    public List<DocumentLine> replaceAll(Actor actor, UUID documentId, List<DocumentLineDto> dtos) {
        Record document = recordAccess.assertWritable(actor, documentId);
        if (!DOCUMENTS.contains(document.getObjectType().getKey())) {
            throw new BadRequestException("Questo tipo di record non ha righe");
        }

        recordWriter.lock(List.of(document));
        // le righe sono la fattura quanto la testata: bloccare solo RecordsService lascerebbe la porta aperta
        documentLockGuard.assertUnlocked(document);

        // cancella e riscrive: il diff per riga costerebbe più codice di quanto valga
        // e le righe di un documento sono poche decine
        Set<UUID> known = referencedRecords(documentLineRepository.findByDocumentIdOrderByLineNo(documentId));
        documentLineRepository.deleteByDocumentId(documentId);
        documentLineRepository.flush();

        Predicate<Record> readable = recordAccess.readable(actor);
        int lineNo = 1;
        for (DocumentLineDto dto : dtos) {
            DocumentLine line = new DocumentLine();
            line.setDocument(document);
            line.setLineNo(lineNo++);
            line.setKind(dto.kind() != null ? dto.kind() : DocumentLine.LineKind.PRODUCT);
            line.setDescription(dto.description() != null ? dto.description() : "");
            line.setQuantity(dto.quantity() != null ? dto.quantity() : BigDecimal.ONE);
            line.setUnit(dto.unit());
            line.setUnitPrice(dto.unitPrice() != null ? dto.unitPrice() : BigDecimal.ZERO);
            line.setDiscountType(dto.discountType() != null ? dto.discountType() : DocumentLine.DiscountType.PERCENT);
            line.setDiscountValue(dto.discountValue() != null ? dto.discountValue() : BigDecimal.ZERO);

            if (dto.productId() != null) {
                line.setProduct(referenced(dto.productId(), "product", "Articolo non trovato", known, readable));
            }
            if (dto.vatRateId() != null) {
                // niente permesso di lettura: le aliquote sono una tabella di sistema, servono a chiunque scriva un documento
                Record rate = referenced(dto.vatRateId(), "vat_rate", "Aliquota IVA non trovata", known, r -> true);
                line.setVatRate(rate);
                // la percentuale viene copiata sulla riga: se domani l'aliquota
                // viene modificata, i documenti già emessi non devono cambiare
                line.setVatPercent(new BigDecimal(String.valueOf(
                        rate.getData().getOrDefault("rate", "0"))));
            }

            documentLineCalculator.recalculate(line);
            documentLineRepository.save(line);
        }

        List<DocumentLine> saved = documentLineRepository.findByDocumentIdOrderByLineNo(documentId);
        writeTotals(actor, document, saved, true);
        return saved;
    }

    // I totali li calcola DocumentTotalService e basta: sono gli stessi numeri che finiscono nel PDF
    // e, domani, nell'XML della fattura elettronica. Qui si persistono soltanto dentro Record.data,
    // per avere colonne di lista filtrabili e ordinabili ("Totale parziale", "Sub totale").
    // Ricalcolati a ogni salvataggio delle righe
    private void writeTotals(Actor actor, Record document, List<DocumentLine> lines, boolean workflows) {
        DocumentTotals totals = documentTotalService.compute(document, lines);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("subtotal", totals.linesNet());
        data.put("vatTotal", totals.vat());
        data.put("total", totals.total());
        // il vecchio importo della fattura è nascosto, ma report, esportazioni e workflow possono ancora leggerlo
        if ("invoice".equals(document.getObjectType().getKey())) data.put("amount", totals.total());

        recordWriter.update(actor, document, data,
                new WriteOptions(null, null, null, null, WriteOrigin.SYSTEM, workflows));
    }

    // usata dalle revisioni e dalla conversione preventivo
    @Transactional
    public void copyLines(Actor actor, UUID fromDocumentId, UUID toDocumentId) {
        Record target = recordRepository.findById(toDocumentId).orElseThrow();
        List<DocumentLine> source = documentLineRepository.findByDocumentIdOrderByLineNo(fromDocumentId);
        // un documento importato senza righe ha solo i totali: ricalcolarli da zero righe li azzererebbe
        if (source.isEmpty() && target.getData() != null && target.getData().get("total") != null) return;
        for (DocumentLine original : source) {
            DocumentLine copy = new DocumentLine();
            copy.setDocument(target);
            copy.setLineNo(original.getLineNo());
            copy.setKind(original.getKind());
            copy.setProduct(original.getProduct());
            copy.setDescription(original.getDescription());
            copy.setQuantity(original.getQuantity());
            copy.setUnit(original.getUnit());
            copy.setUnitPrice(original.getUnitPrice());
            copy.setDiscountType(original.getDiscountType());
            copy.setDiscountValue(original.getDiscountValue());
            copy.setVatRate(original.getVatRate());
            copy.setVatPercent(original.getVatPercent());
            copy.setNetTotal(original.getNetTotal());
            copy.setVatTotal(original.getVatTotal());
            copy.setGrossTotal(original.getGrossTotal());
            documentLineRepository.save(copy);
        }
        // il documento è appena nato: per le automazioni è una creazione sola, non anche una modifica
        writeTotals(actor, target, documentLineRepository.findByDocumentIdOrderByLineNo(toDocumentId), false);
    }

    // l'articolo o l'aliquota di una riga dev'essere del tipo giusto e visibile a chi scrive: il titolo dell'articolo torna
    // nella risposta. Quelli già sul documento restano ammessi, anche se messi da qualcuno che vede di più o cestinati dopo
    private Record referenced(UUID id, String type, String notFound, Set<UUID> known, Predicate<Record> visible) {
        return recordRepository.findById(id)
                .filter(r -> type.equals(r.getObjectType().getKey()))
                .filter(r -> known.contains(id) || (!r.isDeleted() && visible.test(r)))
                .orElseThrow(() -> new BadRequestException(notFound));
    }

    private Set<UUID> referencedRecords(List<DocumentLine> lines) {
        Set<UUID> ids = new HashSet<>();
        for (DocumentLine line : lines) {
            if (line.getProduct() != null) ids.add(line.getProduct().getId());
            if (line.getVatRate() != null) ids.add(line.getVatRate().getId());
        }
        return ids;
    }
}