package it.northleap.backend.services;

import it.northleap.backend.dtos.CreateNoteDto;
import it.northleap.backend.entities.Record;
import it.northleap.backend.entities.RecordNote;
import it.northleap.backend.exceptions.NotFoundException;
import it.northleap.backend.exceptions.RbacDeniedException;
import it.northleap.backend.repositories.RecordNoteRepository;
import it.northleap.backend.repositories.UserRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

// Note sui record. RBAC dinamico come RelationsService: la risorsa è l'objectType.key del record,
// quindi niente @RequirePerm — leggere le note richiede READ sul tipo, scriverne WRITE.
// L'eliminazione è riservata all'autore (una nota è una voce personale della timeline).
@Service
@RequiredArgsConstructor
public class NotesService {

    private final RecordNoteRepository recordNoteRepository;
    private final UserRepository userRepository;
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
        note.setAuthorName(resolveAuthorName(actor));
        note.setBody(dto.getBody().trim());
        note.setCustomerVisible(customerVisible);
        return recordNoteRepository.save(note);
    }

    @Transactional
    public void remove(Actor actor, UUID noteId) {
        RecordNote note = recordNoteRepository.findById(noteId)
                .orElseThrow(() -> new NotFoundException("Nota non trovata"));
        if (!actor.id().equals(note.getAuthorId())) {
            throw new RbacDeniedException("Puoi eliminare solo le tue note");
        }
        recordNoteRepository.delete(note);
    }

    // nome visualizzato: nome dell'utente se attore USER, altrimenti email o etichetta API key
    private String resolveAuthorName(Actor actor) {
        if (actor.type() == ActorType.USER) {
            return userRepository.findById(actor.id())
                    .map(u -> u.getName() != null && !u.getName().isBlank() ? u.getName() : u.getEmail())
                    .orElse(actor.email() != null ? actor.email() : "Utente");
        }
        return actor.email() != null ? actor.email() : "API key";
    }
}
