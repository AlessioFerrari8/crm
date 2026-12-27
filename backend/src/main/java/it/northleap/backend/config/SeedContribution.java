package it.northleap.backend.config;

import java.util.List;
import java.util.Map;

// tipi e campi che una funzione porta con sé, senza passare da ObjectTypeSeeder: chi ne ha bisogno registra un bean.
// I campi si aggiungono in coda ai tipi già presenti, una volta sola: se l'utente ne cancella uno non torna
public interface SeedContribution {

    default List<ObjectSpec> types() {
        return List.of();
    }

    // chiave del tipo -> campi da aggiungere
    default Map<String, List<FieldSpec>> fields() {
        return Map.of();
    }

    // "tipo.campo" -> opzioni nuove di un campo che c'è già. Senza, un valore nuovo verrebbe rifiutato su ogni database
    // esistente. Si aggiungono in coda e una volta sola: nomi, colori e ordine scelti dall'utente restano
    default Map<String, List<Map<String, Object>>> options() {
        return Map.of();
    }
}
