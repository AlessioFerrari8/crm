package app.crm.services;

import java.util.Map;
import java.util.UUID;

// un'automazione in coda: quello che serve per eseguirla più tardi, anche dopo un riavvio. recordId è null se non c'è un record,
// deleted dice che è atteso nel cestino. status e changed sono i valori che l'hanno fatta partire: quando tocca a lei il record
// può essere già andato avanti. changed è null se non è partita da una modifica
public record WorkflowJob(UUID recordId, boolean deleted, WorkflowChain chain, String status, Map<String, Object> changed) {
}
