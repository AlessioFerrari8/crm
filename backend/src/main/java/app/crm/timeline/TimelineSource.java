package app.crm.timeline;

import java.util.List;
import java.util.Set;

// Una specie di voci della cronologia: chi ne aggiunge una registra un bean. Filtra sui record di TimelineQuery dentro la
// query, che sono già quelli leggibili, e aggiunge i permessi che i record non dicono (ore, attività)
public interface TimelineSource {

    Set<String> kinds();

    // al massimo limit voci più vecchie del cursore, dalla più recente
    List<TimelineItem> fetch(TimelineQuery q);
}
