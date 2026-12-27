package app.crm.dtos;

import app.crm.entities.Record;

import java.util.List;
import java.util.Map;

public record RecordQueryResponse(
        List<Record> items,
        long total,
        int page,
        int pageSize,
        ObjectTypeView object,
        Map<String, String> relationTitles
) {
}
