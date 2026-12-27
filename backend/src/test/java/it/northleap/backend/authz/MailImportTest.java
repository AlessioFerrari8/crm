package it.northleap.backend.authz;

import it.northleap.backend.entities.FileObject;
import it.northleap.backend.entities.MailboxConfig;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.User;
import it.northleap.backend.repositories.FileObjectRepository;
import it.northleap.backend.services.MailMessageImporter;
import it.northleap.backend.services.RecordQueryService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Transazioni e file veri: con FileStorageService finto non si vedeva che un allegato rifiutato annullava anche il ticket. */
class MailImportTest extends AbstractAuthzTest {

    private static final Session SESSION = Session.getInstance(new Properties());

    @Autowired private MailMessageImporter importer;
    @Autowired private RecordQueryService recordQueryService;
    @Autowired private FileObjectRepository files;

    @Test
    void aRefusedAttachmentDoesNotLoseTheTicket() throws Exception {
        User agent = user(systemRole("owner"));
        MailboxConfig box = new MailboxConfig();
        box.setLabel("Assistenza");
        box.setDefaultOwnerId(agent.getId());
        String id = "<" + UUID.randomUUID() + "@example.test>";
        String longName = "contratto ".repeat(40) + ".pdf";

        importer.importMessage(box, message(id, "script.js", longName));

        Record ticket = recordQueryService.findIdByFieldValue(objectTypes.findByKey("ticket").orElseThrow().getId(), "messageId", id)
                .flatMap(records::findById).orElseThrow();
        assertThat(files.findByRecordIdOrderByCreatedAtDesc(ticket.getId())).extracting(FileObject::getFilename)
                .singleElement().asString().endsWith(".pdf").hasSizeLessThan(256);
    }

    private static MimeMessage message(String id, String... attachments) throws Exception {
        MimeMultipart parts = new MimeMultipart();
        MimeBodyPart body = new MimeBodyPart();
        body.setText("testo");
        parts.addBodyPart(body);
        for (String name : attachments) {
            MimeBodyPart a = new MimeBodyPart();
            a.setText("contenuto");
            a.setFileName(name);
            a.setDisposition(MimeBodyPart.ATTACHMENT);
            parts.addBodyPart(a);
        }
        MimeMessage m = new MimeMessage(SESSION);
        m.setFrom("cliente@example.test");
        m.setSubject("Aiuto");
        m.setContent(parts);
        m.saveChanges();
        m.setHeader("Message-ID", id);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        m.writeTo(out);
        return new MimeMessage(SESSION, new ByteArrayInputStream(out.toByteArray()));
    }
}
