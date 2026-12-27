package it.northleap.backend.services;

import it.northleap.backend.dtos.ObjectTypeView;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.i18n.Messages;
import it.northleap.backend.i18n.RequestLanguage;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// costruisce ObjectTypeView nella lingua della richiesta. Chi risponde con un tipo passa da qui, mai dall'entità
@Service
@RequiredArgsConstructor
public class ObjectTypeViews {

    // le sezioni di serie si salvano con il nome italiano; una scritta dall'utente si mostra com'è
    private static final Map<String, String> SECTIONS = Map.of(
            "Dati principali", "SECTION_MAIN",
            "Indirizzo", "SECTION_ADDRESS",
            "Fatturazione", "SECTION_BILLING",
            "Marketing", "SECTION_MARKETING");

    private final RequestLanguage language;
    private final Messages messages;
    private final EntityManager entityManager;

    public ObjectTypeView of(ObjectType type) {
        boolean hasRecords = !entityManager.createQuery("select 1 from Record r where r.objectType.id = :id", Integer.class)
                .setParameter("id", type.getId()).setMaxResults(1).getResultList().isEmpty();
        return of(type, hasRecords);
    }

    // per chi lo sa già, come un elenco che ha appena trovato dei record
    public ObjectTypeView of(ObjectType type, boolean hasRecords) {
        String wanted = language.current();
        return ObjectTypeView.of(type, wanted, section -> sectionName(section, wanted), hasRecords);
    }

    // una domanda sola per tutto l'elenco
    public List<ObjectTypeView> of(List<ObjectType> types) {
        Set<UUID> used = new HashSet<>(entityManager
                .createQuery("select distinct r.objectType.id from Record r", UUID.class).getResultList());
        return types.stream().map(t -> of(t, used.contains(t.getId()))).toList();
    }

    private String sectionName(String section, String language) {
        String code = SECTIONS.get(section);
        return code == null ? section : messages.text(code, Map.of(), language);
    }
}
