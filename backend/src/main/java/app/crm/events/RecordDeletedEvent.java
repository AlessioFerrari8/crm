package app.crm.events;

import app.crm.entities.Record;

public record RecordDeletedEvent(String objectKey, Record record) {
}
