package it.northleap.backend.services.today;

import it.northleap.backend.security.Actor;

import java.time.ZonedDateTime;
import java.util.Optional;

// Un blocco della pagina Oggi: chi ne aggiunge uno scrive un bean che implementa questa interfaccia. Il fuso dei giorni
// è quello di `now`. Senza permesso di lettura il blocco non c'è, non è un errore
public interface TodaySource {

    String key();

    int order();

    Optional<TodayBlock> load(Actor actor, ZonedDateTime now);

    // l'elenco intero dietro "Mostra tutte"
    default Optional<TodayBlock> loadAll(Actor actor, ZonedDateTime now) {
        return load(actor, now);
    }
}
