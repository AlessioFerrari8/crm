package it.northleap.backend.config;

import it.northleap.backend.dtos.PdfCompanyView;
import it.northleap.backend.dtos.PdfDocView;
import it.northleap.backend.dtos.PdfLineView;
import it.northleap.backend.dtos.PdfTotalsView;
import it.northleap.backend.dtos.PdfVatRowView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// I template di stampe e campagne li scrive un utente dall'interfaccia: devono poter leggere il modello e nient'altro
class ReadOnlyExpressionEvaluatorTest {

    private final TemplateEngine engine = new PdfTemplateConfig().pdfTemplateEngine();

    @TempDir private Path dir;

    private String render(String html, Map<String, Object> model) {
        Context ctx = new Context(Locale.ITALIAN);
        ctx.setVariables(model);
        return engine.process(html, ctx);
    }

    // Prima dell'elenco dei nodi permessi quelle con ognl.Ognl, Jsoup, PDFBox, HmacUtil e #ctx venivano eseguite: file letti e
    // scritti, richieste HTTP, variabili d'ambiente (cioè tutti i segreti) dentro il PDF
    @ParameterizedTest
    @ValueSource(strings = {
            "T(java.lang.Runtime).getRuntime()",
            "@java.lang.Runtime@getRuntime().exec('id')",
            "new java.io.File('CANARINO').createNewFile()",
            "@ognl.Ognl@getValue('new java.io.File(\"CANARINO\").createNewFile()', null)",
            "@ognl.Ognl@getValue('@java.lang.System@getenv()', null)",
            "new org.apache.pdfbox.pdmodel.PDDocument().save('CANARINO')",
            "new org.apache.pdfbox.io.RandomAccessReadBufferedFile('/etc/hostname').length()",
            "@org.jsoup.Jsoup@connect('http://127.0.0.1:9/')",
            "@it.northleap.backend.services.HmacUtil@sha256Hex('chiave', 'testo')",
            "@java.lang.Integer@MAX_VALUE",
            "#strings.isEmpty(@it.northleap.backend.services.HmacUtil@sha256Hex('chiave', 'testo'))",
            "r[@it.northleap.backend.services.HmacUtil@sha256Hex('chiave', 'testo')]",
            "('@java.lang.System@getenv()')(null)",
            ":[@java.lang.System@getenv()]",
            "#@java.util.HashMap@{'a': 1}",
            "r instanceof it.northleap.backend.services.SecretCipher",
            "''.getClass().forName('java.lang.Runtime')",
            "#ctx.getConfiguration().getTemplateManager()",
            "#root", "#vars", "#this", "#locale.setDefault(#locale)",
            "#conversions.convert(r, 'java.lang.Runtime')",
            "getConfiguration()",
            "r.put('firstName', 'cambiato')",
            "r.firstName = 'cambiato'",
            "r.clear()"
    })
    void un_espressione_che_non_legge_il_modello_non_parte(String payload) {
        String expression = payload.replace("CANARINO", dir.resolve("canarino").toString());
        Map<String, Object> data = new HashMap<>(Map.of("firstName", "Mario", "evil", "${" + expression + "}"));

        for (String html : List.of(
                "<p th:text=\"${" + expression.replace("\"", "&quot;") + "}\">x</p>",
                "<p>[[${" + expression + "}]]</p>",
                "<p th:object=\"${r}\"><b th:text=\"*{" + expression.replace("\"", "&quot;") + "}\">x</b></p>",
                // il valore di un campo diventa codice solo se il template lo chiede con __${...}__
                "<p th:text=\"__${r.evil}__\">x</p>")) {
            assertThatThrownBy(() -> render(html, Map.of("r", data))).as(html).rootCause().hasMessageContaining("non consentita");
        }
        assertThat(dir).isEmptyDirectory();
        assertThat(data).containsEntry("firstName", "Mario");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "${r.firstName}|Mario",
            "${r['firstName']}|Mario",
            "${r.get('firstName')}|Mario",
            "${r.manca} ?: 'cliente'|cliente",
            "${r.company.name}|Rossi Srl",
            "${r.firstName.toUpperCase()}|MARIO",
            "${#strings.toUpperCase(r.firstName)}|MARIO",
            "${#strings.isEmpty(r.manca) ? 'vuoto' : 'pieno'}|vuoto",
            "${#numbers.formatDecimal(r.total, 1, 'POINT', 2, 'COMMA')}|1.234,50",
            "${#lists.size(r.tags)}|2",
            "${r.tags.size() > 1 and !r.tags.isEmpty()}|true",
            "${r.tags[0] + ', ' + r.tags[1]}|nuovo, vip",
            "${r.total * 2}|2469.0",
            "${r.city in {'Trento', 'Rovereto'}}|true",
            "'P.IVA ' + ${r.vat}|P.IVA 01234567890",
            "${r.active} ? 'attivo' : 'sospeso'|attivo"
    }, quoteCharacter = '~')
    void i_template_normali_funzionano(String expression, String expected) {
        Map<String, Object> data = Map.of("firstName", "Mario", "company", Map.of("name", "Rossi Srl"), "total", 1234.5,
                "tags", List.of("nuovo", "vip"), "city", "Rovereto", "vat", "01234567890", "active", true);

        assertThat(render("<p th:text=\"" + expression + "\">x</p>", Map.of("r", data))).isEqualTo("<p>" + expected + "</p>");
    }

    @Test
    void il_template_di_sistema_si_stampa() throws Exception {
        String html = new ClassPathResource("pdf/default-document.html").getContentAsString(StandardCharsets.UTF_8);
        Map<String, Object> model = Map.of(
                "company", new PdfCompanyView("NorthLeap", "Via Roma 1", "01234567890", "", "info@example.test", "", false),
                "doc", new PdfDocView("2026-3", "Preventivo", "Preventivo", "26/12/2026", "Rossi Srl", "Corso Italia 2", "Grazie", "30 giorni",
                        Map.of(), Map.of("reference", "Ordine 7")),
                "lines", List.of(
                        new PdfLineView(1, false, "Consulenza", "C-1", "2", "ore", "50,00 €", "10%", "22%", "90,00 €", new BigDecimal("90")),
                        new PdfLineView(2, true, "Nota sulla riga", "", "", "", "", "", "", "", BigDecimal.ZERO)),
                "totals", new PdfTotalsView("90,00 €", "0,00 €", false, "5,00 €", true, "95,00 €", "20,90 €", "115,90 €",
                        List.of(new PdfVatRowView("22%", "95,00 €", "20,90 €"))),
                "today", "26/12/2026");

        assertThat(render(html, model)).contains("P.IVA 01234567890", "Preventivo n. 2026-3", " - Rif. Ordine 7", "C-1 - ", "2 ore",
                "class=\"text-line\"", "Spese di trasporto", "115,90 €", "30 giorni").doesNotContain("th:text", "C.F.", "<td>Sconto</td>");
    }
}
