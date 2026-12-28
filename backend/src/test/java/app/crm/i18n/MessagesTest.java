package app.crm.i18n;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\w+}");

    private final Messages messages = new Messages();

    MessagesTest() throws IOException { }

    @Test
    void everyTextIsInBothLanguagesWithTheSameParameters() {
        assertEquals(messages.all("it").keySet(), messages.all("en").keySet());
        messages.all("it").forEach((code, text) ->
                assertEquals(placeholders(text), placeholders(messages.all("en").get(code)), code));
    }

    @Test
    void parametersFillTheTextAndAnUnknownCodeStaysACode() {
        assertEquals("There is already a type with the key \"boat\".",
                messages.text("OBJECT_KEY_TAKEN", Map.of("key", "boat"), "en"));
        assertEquals("Esiste già un tipo con la chiave \"boat\".",
                messages.text("OBJECT_KEY_TAKEN", Map.of("key", "boat"), "fr"));
        assertEquals("NEVER_WRITTEN", messages.text("NEVER_WRITTEN", Map.of(), "it"));
    }

    @Test
    void anInvalidCronSaysInWordsWhyTheAutomationWillNotStart() {
        assertTrue(messages.text("WORKFLOW_CRON_INVALID", Map.of(), "it").contains("orario"));
        assertTrue(messages.text("WORKFLOW_CRON_INVALID", Map.of(), "en").contains("schedule"));
    }

    private static java.util.Set<String> placeholders(String text) {
        return PLACEHOLDER.matcher(text).results().map(java.util.regex.MatchResult::group)
                .collect(java.util.stream.Collectors.toSet());
    }
}
