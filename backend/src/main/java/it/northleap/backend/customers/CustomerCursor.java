package it.northleap.backend.customers;

import it.northleap.backend.exceptions.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

// dove riprendere l'elenco: l'ultima coppia (titolo minuscolo, id) già mostrata
record CustomerCursor(String title, UUID id) {

    private static final int ID_LENGTH = 36;

    String encode() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((id + title).getBytes(StandardCharsets.UTF_8));
    }

    static CustomerCursor decode(String cursor) {
        try {
            String text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String id = text.substring(0, ID_LENGTH);
            UUID uuid = UUID.fromString(id);
            // Postgres non accetta il carattere nullo in un testo
            if (!uuid.toString().equals(id) || text.indexOf('\0') >= 0) {
                throw new BadRequestException("Cursore non valido");
            }
            return new CustomerCursor(text.substring(ID_LENGTH), uuid);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new BadRequestException("Cursore non valido");
        }
    }
}
