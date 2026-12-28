package app.crm.services;

import app.crm.authz.AbstractAuthzTest;
import app.crm.dtos.DocumentLineDto;
import app.crm.entities.DocumentLine;
import app.crm.entities.Record;
import app.crm.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentLineDefaultsTest extends AbstractAuthzTest {

    @Autowired private DocumentLineService lines;

    @Test
    void aLineWithoutKindAndDiscountTypeTakesTheDefaults() {
        User owner = user(systemRole("owner"));
        Record quote = record("quote", owner, "number", "DF-1", "subject", "Predefiniti", "status", "draft");

        List<DocumentLine> saved = lines.replaceAll(actor(owner), quote.getId(), List.of(
                new DocumentLineDto(null, null, "Voce", BigDecimal.ONE, null, BigDecimal.TEN, null, null, null)));

        assertThat(saved).singleElement().satisfies(line -> {
            assertThat(line.getKind()).isEqualTo(DocumentLine.LineKind.PRODUCT);
            assertThat(line.getDiscountType()).isEqualTo(DocumentLine.DiscountType.PERCENT);
            assertThat(line.getNetTotal()).isEqualByComparingTo("10");
        });
    }
}
