package app.crm.dtos;

import app.crm.entities.Record;
import app.crm.entities.RecordLink;

import java.util.List;
import java.util.Map;

public record RecordDetailResponse(
        Record record,
        List<RecordLink> outgoing,
        List<RecordLink> incoming,
        Map<String, String> relationTitles,
        ObjectTypeView object
) {
}
