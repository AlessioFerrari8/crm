package app.crm.events;

import app.crm.entities.Record;
import app.crm.services.WorkflowChain;
import app.crm.services.WriteOrigin;

// workflows: false se chi ha scritto non vuole far partire automazioni. chain: le automazioni che hanno portato qui
public record RecordCreatedEvent(String objectKey, Record record, WriteOrigin origin, boolean workflows, WorkflowChain chain) {
}
