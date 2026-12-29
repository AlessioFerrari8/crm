package app.crm.timeline;

import app.crm.entities.FileObject;

import java.util.UUID;

public record TimelineFile(UUID id, String name, String mime, long size) {

    static TimelineFile of(FileObject file) {
        return new TimelineFile(file.getId(), file.getFilename(), file.getMime(), file.getSize());
    }
}
