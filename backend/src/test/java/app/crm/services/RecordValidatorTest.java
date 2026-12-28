package app.crm.services;

import app.crm.modules.AllModulesOn;
import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.exceptions.RecordValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RecordValidatorTest {

    private RecordValidator validator;

    @BeforeEach
    void setUp() {
        validator = new RecordValidator(AllModulesOn.service());
    }

    private FieldDef field(String key, FieldType type) {
        FieldDef f = new FieldDef();
        f.setKey(key);
        f.setLabel(key);
        f.setType(type);
        return f;
    }

    @Test
    void requiredFieldMissingThrows() {
        FieldDef f = field("name", FieldType.TEXT);
        f.setRequired(true);

        assertThrows(RecordValidationException.class, () -> validator.validate(List.of(f), Map.of()));
    }

    // chi legge l'errore deve sapere quale campo, in quale lingua e con quale limite
    @Test
    void errorsCarryACodeTheFieldAndTheLimit() {
        FieldDef amount = field("amount", FieldType.NUMBER);
        amount.setLabel("Importo");
        amount.setMax(1000f);

        RecordValidationException e = assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(amount), Map.of("amount", 1001)));

        assertEquals("FIELD_VALUE_TOO_BIG", e.getCode());
        assertEquals(Map.of("key", "amount", "field", "Importo", "limit", "1000"), e.getParams());
    }

    @Test
    void defaultValueAppliedWhenMissing() {
        FieldDef f = field("priority", FieldType.TEXT);
        f.setDefaultValue("low");

        Map<String, Object> out = validator.validate(List.of(f), Map.of());

        assertEquals("low", out.get("priority"));
    }

    @Test
    void numberWithinBoundsPasses() {
        FieldDef f = field("amount", FieldType.NUMBER);
        f.setMin(0f);
        f.setMax(1000f);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("amount", 500));

        assertEquals(500.0, out.get("amount"));
    }

    @Test
    void numberOutOfBoundsThrows() {
        FieldDef f = field("amount", FieldType.NUMBER);
        f.setMax(100f);

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("amount", 500)));
    }

    @Test
    void integerFieldRejectsFraction() {
        FieldDef f = field("qty", FieldType.INTEGER);

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("qty", 3.5)));
    }

    @Test
    void integerFieldCoercesWholeNumber() {
        FieldDef f = field("qty", FieldType.INTEGER);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("qty", 3.0));

        assertEquals(3L, out.get("qty"));
    }

    @Test
    void stringLengthAndPatternEnforced() {
        FieldDef f = field("code", FieldType.TEXT);
        f.setMin(2f);
        f.setMax(5f);
        f.setPattern("^[A-Z]+$");

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("code", "a")));
        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("code", "abc")));

        Map<String, Object> out = validator.validate(List.of(f), Map.of("code", "ABC"));
        assertEquals("ABC", out.get("code"));
    }

    @Test
    void emailValidatedAndLowercased() {
        FieldDef f = field("email", FieldType.EMAIL);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("email", "User@Example.com"));
        assertEquals("user@example.com", out.get("email"));

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("email", "not-an-email")));
    }

    @Test
    void urlMustBeAbsolute() {
        FieldDef f = field("website", FieldType.URL);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("website", "https://example.com"));
        assertEquals("https://example.com", out.get("website"));

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("website", "not a url")));
    }

    @Test
    void colorMustBeHex() {
        FieldDef f = field("brandColor", FieldType.COLOR);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("brandColor", "#0A84FF"));
        assertEquals("#0A84FF", out.get("brandColor"));

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("brandColor", "blue")));
    }

    @Test
    void booleanCoercedFromStringAndNative() {
        FieldDef f = field("done", FieldType.BOOLEAN);

        assertEquals(true, validator.validate(List.of(f), Map.of("done", "true")).get("done"));
        assertEquals(true, validator.validate(List.of(f), Map.of("done", "1")).get("done"));
        assertEquals(false, validator.validate(List.of(f), Map.of("done", "no")).get("done"));
        assertEquals(true, validator.validate(List.of(f), Map.of("done", Boolean.TRUE)).get("done"));
    }

    @Test
    void selectEnforcesOptionsWhitelist() {
        FieldDef f = field("status", FieldType.SELECT);
        f.setOptions(List.of(Map.of("value", "new", "label", "Nuovo"), Map.of("value", "lost", "label", "Perso")));

        Map<String, Object> out = validator.validate(List.of(f), Map.of("status", "new"));
        assertEquals("new", out.get("status"));

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("status", "unknown")));
    }

    @Test
    void multiselectNormalizedToList() {
        FieldDef f = field("tags", FieldType.MULTISELECT);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("tags", "vip"));
        assertEquals(List.of("vip"), out.get("tags"));

        Map<String, Object> out2 = validator.validate(List.of(f), Map.of("tags", List.of("vip", "urgent")));
        assertEquals(List.of("vip", "urgent"), out2.get("tags"));
    }

    @Test
    void relationSingleNormalizesToFirstElement() {
        FieldDef f = field("company", FieldType.RELATION);
        f.setConfig(Map.of("multiple", false));

        Map<String, Object> out = validator.validate(List.of(f), Map.of("company", List.of("id-1", "id-2")));
        assertEquals("id-1", out.get("company"));
    }

    @Test
    void relationMultipleNormalizesToList() {
        FieldDef f = field("products", FieldType.RELATION);
        f.setConfig(Map.of("multiple", true));

        Map<String, Object> out = validator.validate(List.of(f), Map.of("products", "id-1"));
        assertEquals(List.of("id-1"), out.get("products"));
    }

    @Test
    void dateNormalizedToIsoDate() {
        FieldDef f = field("closeDate", FieldType.DATE);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("closeDate", "2026-06-19T10:00:00Z"));
        assertEquals("2026-06-19", out.get("closeDate"));
    }

    @Test
    void invalidDateThrows() {
        FieldDef f = field("closeDate", FieldType.DATE);

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("closeDate", "not-a-date")));
    }

    @Test
    void datetimeNormalizedToInstant() {
        FieldDef f = field("dueAt", FieldType.DATETIME);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("dueAt", "2026-06-19T10:00:00Z"));
        assertEquals("2026-06-19T10:00:00Z", out.get("dueAt"));
    }

    @Test
    void geoRequiresLatLng() {
        FieldDef f = field("location", FieldType.GEO);

        Map<String, Object> out = validator.validate(List.of(f), Map.of("location", Map.of("lat", 45.0, "lng", 9.0)));
        assertEquals(Map.of("lat", 45.0, "lng", 9.0), out.get("location"));

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("location", Map.of("lat", 45.0))));
    }

    @Test
    void deriveTitlePrefersKnownKeys() {
        FieldDef textField = field("subject", FieldType.TEXT);
        String title = validator.deriveTitle(List.of(textField), Map.of("subject", "Hello", "name", "World"));
        assertEquals("World", title); // "name" ha priorità su "subject" nell'ordine TITLE_KEYS
    }

    @Test
    void deriveTitleFallsBackToFirstNameLastName() {
        String title = validator.deriveTitle(List.of(), Map.of("firstName", "Luca", "lastName", "Ferrari"));
        assertEquals("Luca Ferrari", title);
    }

    @Test
    void deriveTitleDefaultsToSenzaTitolo() {
        String title = validator.deriveTitle(List.of(), Map.of());
        assertEquals("Senza titolo", title);
    }

    @Test
    void deriveStatusUsesStatusTypeField() {
        FieldDef statusField = field("stage", FieldType.STATUS);
        String status = validator.deriveStatus(List.of(statusField), Map.of("stage", "won"));
        assertEquals("won", status);
    }

    @Test
    void deriveStatusReturnsNullWhenAbsent() {
        String status = validator.deriveStatus(List.of(), Map.of());
        assertNull(status);
    }

    @Test
    void theDefaultIsForNewRecordsOnly() {
        FieldDef status = field("status", FieldType.TEXT);
        status.setDefaultValue("draft");
        FieldDef type = field("type", FieldType.TEXT);
        type.setDefaultValue("private");
        type.setRequired(true);

        assertEquals(Map.of("status", "draft", "type", "private"), validator.validate(List.of(status, type), Map.of()));
        assertEquals(Map.of("type", "private"), validator.validate(List.of(status, type), Map.of(), false));
    }

    @Test
    void moneyIsReadHoweverItIsWritten() {
        FieldDef f = field("amount", FieldType.CURRENCY);
        Map<Object, String> cases = Map.ofEntries(
                Map.entry("1.234,56", "1234.56"), Map.entry("1,234.56", "1234.56"), Map.entry("1234,5", "1234.50"),
                Map.entry("1.234", "1234.00"), Map.entry("1.234.567", "1234567.00"), Map.entry("0.125", "0.125"), Map.entry(0.0125, "0.0125"), Map.entry(0.00125, "0.0013"),
                Map.entry("€ 90", "90.00"), Map.entry("1 234,56 €", "1234.56"), Map.entry("-1.234,56", "-1234.56"),
                Map.entry(1234.56, "1234.56"), Map.entry(0.1 + 0.2, "0.30"), Map.entry(1000, "1000.00"));

        cases.forEach((written, expected) -> assertEquals(new BigDecimal(expected),
                validator.validate(List.of(f), Map.of("amount", written)).get("amount"), String.valueOf(written)));
    }

    @Test
    void whatIsNotAnAmountIsRefused() {
        FieldDef f = field("amount", FieldType.CURRENCY);

        for (Object wrong : List.of("01.02.2026", "1,2,3", "dieci", "12abc", "1e999999999", "€", Double.NaN,
                "123456789012345678")) {
            assertThrows(RecordValidationException.class,
                    () -> validator.validate(List.of(f), Map.of("amount", wrong)), String.valueOf(wrong));
        }
    }

    @Test
    void moneyRespectsTheLimitsOfTheField() {
        FieldDef f = field("amount", FieldType.CURRENCY);
        f.setMin(0f);

        assertThrows(RecordValidationException.class,
                () -> validator.validate(List.of(f), Map.of("amount", "-0,01")));
    }

    // un peso di 1.234 kg non è una tonnellata
    @Test
    void outsideMoneyASingleDotIsAlwaysDecimal() {
        FieldDef f = field("weight", FieldType.DECIMAL);

        assertEquals(1.234, validator.validate(List.of(f), Map.of("weight", "1.234")).get("weight"));
        assertEquals(1.5, validator.validate(List.of(f), Map.of("weight", "1,5")).get("weight"));
    }

    @Test
    void personIsTitledWithTheFullName() {
        List<FieldDef> fields = List.of(field("firstName", FieldType.TEXT), field("lastName", FieldType.TEXT));

        assertEquals("Mario Rossi", validator.deriveTitle(fields, Map.of("firstName", "Mario", "lastName", "Rossi")));
        assertEquals("Mario", validator.deriveTitle(fields, Map.of("firstName", "Mario", "lastName", "")));
    }
}
