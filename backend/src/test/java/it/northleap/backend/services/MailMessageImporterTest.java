package it.northleap.backend.services;

import it.northleap.backend.dtos.CreateNoteDto;
import it.northleap.backend.dtos.UpsertRecordDto;
import it.northleap.backend.entities.FieldDef;
import it.northleap.backend.entities.FieldType;
import it.northleap.backend.entities.MailboxConfig;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.RecordNote;
import it.northleap.backend.entities.User;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.repositories.UserRepository;
import it.northleap.backend.repositories.UserRoleRepository;
import jakarta.activation.DataHandler;
import jakarta.mail.BodyPart;
import jakarta.mail.FolderClosedException;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.unit.DataSize;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MailMessageImporterTest {

    private static final Session SESSION = Session.getInstance(new Properties());

    @Mock private RecordsService recordsService;
    @Mock private RecordRepository recordRepository;
    @Mock private RecordQueryService recordQueryService;
    @Mock private ObjectTypeRepository objectTypeRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserRoleRepository userRoleRepository;
    @Mock private FileStorageService fileStorageService;
    @Mock private NotesService notesService;
    @InjectMocks private MailMessageImporter importer;

    private final MailboxConfig box = new MailboxConfig();
    private final ObjectType ticketType = new ObjectType();

    @BeforeEach
    void setUp() {
        box.setLabel("Assistenza");
        box.setDefaultOwnerId(UUID.randomUUID());
        ticketType.setId(UUID.randomUUID());
        when(userRepository.findById(box.getDefaultOwnerId())).thenReturn(Optional.of(new User()));
        when(objectTypeRepository.findByKey("ticket")).thenReturn(Optional.of(ticketType));
        RecordNote note = new RecordNote();
        note.setCustomerVisible(true);
        when(notesService.createFromMail(any(), any(), any(), any())).thenReturn(note);
        when(recordsService.createInternal(any(), eq("ticket"), any(), any())).thenReturn(record(UUID.randomUUID(), Map.of()));
    }

    // il cliente risponde all'assistenza: niente codice nell'oggetto, ma la conversazione cita il suo primo messaggio
    @Test
    void una_risposta_senza_codice_ritrova_il_ticket_e_porta_i_suoi_allegati() throws Exception {
        Record ticket = record(UUID.randomUUID(), Map.of("messageId", "<primo@example.test>"));
        when(recordQueryService.findIdByFieldValue(ticketType.getId(), "messageId", "<primo@example.test>")).thenReturn(Optional.of(ticket.getId()));
        when(recordRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));
        MimeMessage reply = message("Re: Aiuto", "ecco il contratto", new byte[10]);
        reply.setHeader("References", "<primo@example.test>\r\n <risposta@assistenza.test>");

        importer.importMessage(box, reply);

        verify(recordsService, never()).createInternal(any(), any(), any(), any());
        verify(fileStorageService).store(any(), eq(box.getDefaultOwnerId()), eq(ticket.getId()), eq(true));
    }

    // la caduta arriva dallo stream come IOException: il ticket nasceva senza il file e il messaggio non si rileggeva più
    @Test
    void se_la_connessione_cade_su_un_allegato_il_messaggio_si_rilegge() throws Exception {
        MimeMessage message = spy(message("Aiuto", "testo", new byte[10]));
        BodyPart part = mock(BodyPart.class);
        when(part.getDisposition()).thenReturn(Part.ATTACHMENT);
        when(part.getFileName()).thenReturn("contratto.pdf");
        when(part.getInputStream()).thenThrow(new IOException("caduta", new FolderClosedException(null, "caduta")));
        MimeMultipart parts = mock(MimeMultipart.class);
        when(parts.getCount()).thenReturn(1);
        when(parts.getBodyPart(0)).thenReturn(part);
        doReturn(parts).when(message).getContent();

        assertThatThrownBy(() -> importer.importMessage(box, message)).isInstanceOf(FolderClosedException.class);

        verify(recordsService, never()).createInternal(any(), any(), any(), any());
    }

    private static Record record(UUID id, Map<String, Object> data) {
        Record r = new Record();
        r.setId(id);
        r.setData(new HashMap<>(data));
        return r;
    }

    // passato per i byte, come arriva da un server: è così che le parti hanno una dimensione
    private static MimeMessage message(String subject, String text, byte[]... attachments) throws Exception {
        MimeMultipart parts = new MimeMultipart();
        MimeBodyPart body = new MimeBodyPart();
        body.setText(text);
        parts.addBodyPart(body);
        for (byte[] bytes : attachments) {
            MimeBodyPart a = new MimeBodyPart();
            a.setDataHandler(new DataHandler(new ByteArrayDataSource(bytes, "application/pdf")));
            a.setFileName("allegato.pdf");
            a.setDisposition(MimeBodyPart.ATTACHMENT);
            parts.addBodyPart(a);
        }
        MimeMessage m = new MimeMessage(SESSION);
        m.setFrom("cliente@example.test");
        m.setSubject(subject);
        m.setContent(parts);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        m.writeTo(out);
        return new MimeMessage(SESSION, new ByteArrayInputStream(out.toByteArray()));
    }

    private Map<String, Object> createdData() {
        ArgumentCaptor<UpsertRecordDto> dto = ArgumentCaptor.forClass(UpsertRecordDto.class);
        verify(recordsService).createInternal(any(), eq("ticket"), dto.capture(), any());
        return dto.getValue().getData();
    }

    private long storedFiles() {
        return mockingDetails(fileStorageService).getInvocations().size();
    }

    // un allegato si legge tutto in memoria: chiunque conosca l'indirizzo dell'assistenza poteva riempirla
    @Test
    void un_allegato_oltre_il_limite_si_salta_senza_perdere_il_ticket() throws Exception {
        ReflectionTestUtils.setField(importer, "maxAttachment", DataSize.ofKilobytes(10));

        importer.importMessage(box, message("Aiuto", "testo", new byte[20_000], new byte[9_000]));

        assertThat(createdData()).containsEntry("subject", "Aiuto").containsEntry("description", "testo");
        assertThat(storedFiles()).isEqualTo(1);
    }

    @Test
    void un_testo_enorme_non_si_carica() throws Exception {
        importer.importMessage(box, message("Aiuto", "a".repeat(6_000_000)));

        assertThat((String) createdData().get("description")).hasSizeLessThan(200).contains("casella di posta");
    }

    // il codice nell'oggetto si cercava con LIKE nei dati di tutti i record: otto cifre esadecimali sono anche l'inizio di
    // un UUID qualsiasi, e la risposta di un cliente finiva come nota su un contatto o un preventivo
    @Test
    void una_risposta_finisce_sul_ticket_con_quel_codice() throws Exception {
        Record ticket = record(UUID.randomUUID(), Map.of("threadKey", "1a2b3c4d"));
        when(recordQueryService.findIdByFieldValue(ticketType.getId(), "threadKey", "1a2b3c4d")).thenReturn(Optional.of(ticket.getId()));
        when(recordRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));

        importer.importMessage(box, message("Re: Aiuto [#NL-1a2b3c4d]", "grazie"));

        assertThat(mockingDetails(notesService).getInvocations()).hasSize(1);
        verify(recordsService, never()).createInternal(any(), any(), any(), any());
    }

    @Test
    void un_codice_che_nessun_ticket_ha_apre_un_ticket_nuovo() throws Exception {
        Record contact = record(UUID.randomUUID(), Map.of("company", "1a2b3c4d-0000-4000-8000-000000000000"));
        when(recordRepository.findAllReferencing("1a2b3c4d")).thenReturn(List.of(contact));

        importer.importMessage(box, message("Re: Aiuto [#NL-1a2b3c4d]", "grazie"));

        assertThat(createdData()).containsEntry("subject", "Re: Aiuto");
        verify(notesService, never()).create(any(), any(), any(CreateNoteDto.class));
    }

    @Test
    void una_risposta_riapre_il_ticket_chiuso_anche_nella_scheda() throws Exception {
        FieldDef status = new FieldDef();
        status.setKey("status");
        status.setType(FieldType.STATUS);
        ticketType.getFields().add(status);
        Record ticket = record(UUID.randomUUID(), Map.of("threadKey", "1a2b3c4d", "status", "closed"));
        ticket.setObjectType(ticketType);
        ticket.setStatus("closed");
        when(recordQueryService.findIdByFieldValue(ticketType.getId(), "threadKey", "1a2b3c4d")).thenReturn(Optional.of(ticket.getId()));
        when(recordRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));

        importer.importMessage(box, message("Re: Aiuto [#NL-1a2b3c4d]", "ancora rotto"));

        assertThat(ticket.getStatus()).isEqualTo("open");
        assertThat(ticket.getData()).containsEntry("status", "open");
    }
}
