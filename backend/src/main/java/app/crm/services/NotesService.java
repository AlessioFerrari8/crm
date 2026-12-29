package app.crm.services;

import app.crm.dtos.CreateNoteDto;
import app.crm.dtos.UpdateNoteDto;
import app.crm.entities.Record;
import app.crm.entities.RecordNote;
import app.crm.exceptions.ApiException;
import app.crm.repositories.RecordNoteRepository;
import app.crm.security.Actor;
import app.crm.timeline.AuthorNames;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// Note sui record. RBAC dinamico come RelationsService: la risorsa è l'objectType.key del record,
// quindi niente @RequirePerm — leggere le note richiede READ sul tipo, scriverne WRITE.
// Correggerla ed eliminarla è riservato all'autore (una nota è una voce personale della timeline), finché può scrivere sul record.
@Service
@RequiredArgsConstructor
public class NotesService {

    private final RecordNoteRepository recordNoteRepository;
    private final AuthorNames authorNames;
    private final RecordAccessService recordAccess;

    public List<RecordNote> list(Actor actor, UUID recordId) {
        recordAccess.assertReadable(actor, recordId);
        return recordNoteRepository.findByRecordIdOrderByCreatedAtDesc(recordId);
    }

    @Transactional
    public RecordNote create(Actor actor, UUID recordId, CreateNoteDto dto) {
        recordAccess.assertWritable(actor, recordId);
        return save(actor, recordId, dto, dto.isCustomerVisible());
    }

    // una risposta arrivata per mail non passa dai permessi: il ticket può essere passato a un collega, e rifiutarla
    // vorrebbe dire perdere il messaggio. Nel portale la rivede il cliente solo se l'ha scritta lui: chiunque abbia
    // l'oggetto giusto può scrivere alla casella, un collega in copia compreso
    @Transactional
    public RecordNote createFromMail(Actor actor, Record ticket, String from, CreateNoteDto dto) {
        Object requester = ticket.getData() == null ? null : ticket.getData().get("fromEmail");
        boolean fromRequester = from != null && requester != null && from.equalsIgnoreCase(requester.toString());
        return save(actor, ticket.getId(), dto, fromRequester);
    }

    private RecordNote save(Actor actor, UUID recordId, CreateNoteDto dto, boolean customerVisible) {
        RecordNote note = new RecordNote();
        note.setRecordId(recordId);
        note.setAuthorId(actor.id());
        note.setAuthorName(authorNames.of(actor));
        note.setBody(dto.getBody().trim());
        note.setCustomerVisible(customerVisible);
        return recordNoteRepository.save(note);
    }

    @Transactional
    public RecordNote update(Actor actor, UUID recordId, UUID noteId, UpdateNoteDto dto) {
        RecordNote note = own(actor, recordId, noteId);
        if (dto.body() != null) note.setBody(dto.body().trim());
        if (dto.customerVisible() != null) note.setCustomerVisible(dto.customerVisible());
        note.setUpdatedAt(Instant.now());
        return recordNoteRepository.save(note);
    }

    @Transactional
    public void remove(Actor actor, UUID recordId, UUID noteId) {
        recordNoteRepository.delete(own(actor, recordId, noteId));
    }

    private RecordNote own(Actor actor, UUID recordId, UUID noteId) {
        recordAccess.assertWritable(actor, recordId);
        RecordNote note = recordNoteRepository.findById(noteId).filter(n -> n.getRecordId().equals(recordId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOTE_NOT_FOUND"));
        if (!actor.id().equals(note.getAuthorId())) throw new ApiException(HttpStatus.FORBIDDEN, "NOTE_NOT_YOURS");
        return note;
    }
}
