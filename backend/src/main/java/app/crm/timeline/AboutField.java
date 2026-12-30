package app.crm.timeline;

import app.crm.config.FieldSpec;
import app.crm.config.SeedContribution;
import app.crm.entities.FieldType;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

// La scheda da cui nasce un'attività da fare o una riunione quando non è un'azienda, un contatto o un progetto, che hanno il
// loro campo: una richiesta, una trattativa, un ticket. Nascosto perché lo scrive il programma, e senza un tipo di arrivo
@Component
class AboutField implements SeedContribution {

    static final String KEY = "about";

    @Override
    public Map<String, List<FieldSpec>> fields() {
        List<FieldSpec> about = List.of(FieldSpec.of(KEY, "Riguarda", FieldType.RELATION).asHidden());
        return Map.of("task", about, "calendar_event", about);
    }
}
