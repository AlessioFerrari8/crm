package app.crm.events;

import app.crm.entities.Record;
import app.crm.services.WriteOrigin;

// workflows: false se chi ha scritto non vuole far partire automazioni. depth: quante automazioni in catena hanno portato qui
public record RecordCreatedEvent(String objectKey, Record record, WriteOrigin origin, boolean workflows, int depth) {
}
