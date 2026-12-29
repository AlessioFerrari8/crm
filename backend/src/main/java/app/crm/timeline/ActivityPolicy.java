package app.crm.timeline;

import app.crm.security.Actor;

// chi può leggere un'attività che non parla di nessun record leggibile (la posta non ancora assegnata a un cliente).
// Basta che un bean dica di sì
public interface ActivityPolicy {

    boolean canRead(Actor actor, Activity activity);
}
