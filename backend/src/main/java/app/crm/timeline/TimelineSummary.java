package app.crm.timeline;

import java.time.Instant;
import java.util.UUID;

// Le due righe sotto il titolo della scheda, null se non c'è niente da dire. at del prossimo passo è come sta scritto nel
// record: un istante o un giorno solo, null se l'attività non ha scadenza
public record TimelineSummary(LastContact lastContact, NextStep nextStep) {

    public record LastContact(Instant at, String kind, String direction, String author) {
    }

    // kind: task, event, reminder
    public record NextStep(String at, String kind, String title, UUID id) {
    }
}
