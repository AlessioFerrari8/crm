package app.crm.services;

// se qualcosa può uscire dal programma: mail, webhook, calendario, lettura delle caselle. Chi deve tenere tutto fermo registra il
// suo bean, al posto di quello sempre aperto di OutboundConfig
public interface OutboundGate {

    boolean open();
}
