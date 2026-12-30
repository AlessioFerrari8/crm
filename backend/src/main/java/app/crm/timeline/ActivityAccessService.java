package app.crm.timeline;

import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.exceptions.ApiException;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.PermAction;
import app.crm.services.RbacService;
import app.crm.services.RecordAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

// Chi può leggere un'attività, deciso in un posto solo: chi ha il permesso sulle attività e può leggere almeno uno dei
// record di cui parla. Vale anche per i suoi file. "Solo i propri" sulle attività limita chi modifica, non chi legge: la
// chiamata di un collega a un mio cliente la devo vedere
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ActivityAccessService {

    private final ActivityRepository activities;
    private final ActivityLinkRepository links;
    private final RecordRepository records;
    private final RecordAccessService recordAccess;
    private final RbacService rbac;
    private final List<ActivityPolicy> policies;

    public boolean canRead(Actor actor, Activity activity) {
        return !activity.isDeleted() && canReadAny(actor)
                && (!readableRecords(actor, activity.getId()).isEmpty()
                || policies.stream().anyMatch(p -> p.canRead(actor, activity)));
    }

    // senza questo permesso le attività non esistono, qualunque record si possa leggere
    public boolean canReadAny(Actor actor) {
        return rbac.resolve(actor.roleIds(), ActivityPermission.RESOURCE, PermAction.READ).allowed();
    }

    public Activity assertReadable(Actor actor, UUID id) {
        return activities.findByIdAndIsDeletedFalse(id).filter(a -> canRead(actor, a))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACTIVITY_NOT_FOUND"));
    }

    public Activity assertEditable(Actor actor, UUID id) {
        Activity activity = assertReadable(actor, id);
        assertCanWrite(actor);
        if (!canEdit(actor, activity.getAuthorId())) throw new ApiException(HttpStatus.FORBIDDEN, "ACTIVITY_NOT_YOURS");
        return activity;
    }

    public boolean canWrite(Actor actor) {
        return writing(actor).allowed();
    }

    public void assertCanWrite(Actor actor) {
        if (!canWrite(actor)) throw new ApiException(HttpStatus.FORBIDDEN, "ACTIVITY_PERMISSION_DENIED");
    }

    // l'autore, o chi può scrivere quelle di tutti. Che la possa leggere lo ha già controllato chi chiama
    public boolean canEdit(Actor actor, UUID authorId) {
        return editableBy(actor).test(authorId);
    }

    // per un elenco: il permesso si legge una volta, poi si chiede per ogni autore
    Predicate<UUID> editableBy(Actor actor) {
        RbacService.Resolution writing = writing(actor);
        return authorId -> writing.allowed() && (writing.scope() != PermScope.OWN || actor.id().equals(authorId));
    }

    // i record collegati che l'attore può leggere, con il loro ruolo
    Map<Record, String> readableRecords(Actor actor, UUID activityId) {
        Map<UUID, String> roles = new LinkedHashMap<>();
        links.findByActivityId(activityId).forEach(l -> roles.put(l.getRecordId(), l.getRole()));
        Map<Record, String> readable = new LinkedHashMap<>();
        records.findAllById(roles.keySet()).stream().filter(r -> !r.isDeleted()).filter(recordAccess.readable(actor))
                .forEach(r -> readable.put(r, roles.get(r.getId())));
        return readable;
    }

    private RbacService.Resolution writing(Actor actor) {
        return rbac.resolve(actor.roleIds(), ActivityPermission.RESOURCE, PermAction.WRITE);
    }
}
