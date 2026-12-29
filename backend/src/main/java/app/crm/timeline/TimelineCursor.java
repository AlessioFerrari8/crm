package app.crm.timeline;

import app.crm.exceptions.ApiException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

// l'ultima voce già mostrata: si riprende da quelle più vecchie, e a parità di orario da quelle con l'id più basso
record TimelineCursor(Instant at, UUID id) {

    private static final Instant FIRST = Instant.parse("0001-01-01T00:00:00Z");
    private static final Instant LAST = Instant.parse("9999-12-31T23:59:59Z");

    String encode() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((at + " " + id).getBytes(StandardCharsets.UTF_8));
    }

    static TimelineCursor decode(String cursor) {
        if (cursor == null || cursor.isEmpty()) return null;
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(" ", 2);
            Instant at = Instant.parse(parts[0]);
            if (at.isBefore(FIRST) || at.isAfter(LAST)) throw new IllegalArgumentException("Out of range");
            return new TimelineCursor(at, UUID.fromString(parts[1]));
        } catch (IllegalArgumentException | DateTimeException | IndexOutOfBoundsException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PARAMETER_INVALID", Map.of("name", "cursor"));
        }
    }
}
