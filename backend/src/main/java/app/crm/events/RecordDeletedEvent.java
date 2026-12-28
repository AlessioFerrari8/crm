package app.crm.events;

import app.crm.entities.Record;
import app.crm.services.WorkflowChain;
import app.crm.services.WriteOrigin;

public record RecordDeletedEvent(String objectKey, Record record, WriteOrigin origin, boolean workflows, WorkflowChain chain) {
}
