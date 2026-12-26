package it.northleap.backend.services;

import it.northleap.backend.config.PdfTemplateConfig;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.UserPreference;
import it.northleap.backend.repositories.DocumentLineRepository;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.repositories.WorkspaceRepository;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class PdfContextBuilderTest {

    private final DocumentLineRepository lines = mock(DocumentLineRepository.class);
    private final PdfContextBuilder builder = new PdfContextBuilder(lines, new DocumentTotalService(lines), mock(RecordRepository.class),
            mock(WorkspaceRepository.class), mock(FileStorageService.class), new MoneyFormatter(), mock(RelationTitleService.class));

    // in OGNL anche leggere una proprietà può chiamare un metodo: doc.data.tags.clear svuota la lista. Se è quella del record, la
    // stampa di un preventivo ne modifica i dati
    @Test
    void un_template_non_puo_modificare_il_documento() {
        ObjectType type = new ObjectType();
        type.setLabel("Preventivo");
        Record quote = new Record();
        quote.setObjectType(type);
        quote.setData(new HashMap<>(Map.of("tags", new ArrayList<>(List.of("nuovo", "vip")), "extra", new HashMap<>(Map.of("a", new ArrayList<>(List.of(1)))))));
        Context ctx = new Context();
        ctx.setVariables(builder.build(quote, new UserPreference()));

        String out = new PdfTemplateConfig().pdfTemplateEngine()
                .process("<p th:text=\"${doc.data.tags}\"></p><p th:text=\"${doc.data.tags.clear}\"></p><p th:text=\"${doc.data.extra.a.clear}\"></p>", ctx);

        assertThat(out).contains("nuovo, vip");
        assertThat(quote.getData()).containsEntry("tags", List.of("nuovo", "vip")).containsEntry("extra", Map.of("a", List.of(1)));
    }
}
