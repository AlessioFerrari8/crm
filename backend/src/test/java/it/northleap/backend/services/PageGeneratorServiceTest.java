package it.northleap.backend.services;

import it.northleap.backend.AbstractIntegrationTest;
import it.northleap.backend.dtos.FieldDefDto;
import it.northleap.backend.dtos.UpdatePageDto;
import it.northleap.backend.entities.FieldType;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.Page;
import it.northleap.backend.repositories.PageRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional
class PageGeneratorServiceTest extends AbstractIntegrationTest {

    @Autowired private PageGeneratorService generator;
    @Autowired private PageService pages;
    @Autowired private PageRepository pageRepository;
    @Autowired private ObjectsService objects;

    @Test
    void addingAFieldKeepsTheUsersLayoutAndTheSystemMark() {
        Map<String, Object> layout = Map.of("columns", List.of("lastName"));
        UpdatePageDto change = new UpdatePageDto();
        change.setLayout(layout);
        pages.update("contact:list", change);

        FieldDefDto field = new FieldDefDto();
        field.setKey("nickname");
        field.setLabel("Soprannome");
        field.setType(FieldType.TEXT);
        ObjectType contact = objects.addField("contact", field);

        Page list = pageRepository.findByKey("contact:list").orElseThrow();
        assertEquals(layout, list.getLayout());
        assertTrue(list.isSystem());
        assertTrue(pageRepository.findByKey("contact:detail").orElseThrow().isSystem());
        assertEquals("custom", contact.getFields().get(contact.getFields().size() - 1).getOrigin());
    }

    @Test
    void untouchedPageFollowsTheFields() {
        ObjectType contact = objects.get("contact");
        contact.setPluralLabel("Persone");

        generator.generate(contact.getId());

        assertEquals("Persone", pageRepository.findByKey("contact:list").orElseThrow().getLabel());
    }
}
