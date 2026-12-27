package app.crm.security;

public enum ActorType {
    USER,
    APIKEY,
    // cliente del portal: usato SOLO per l'audit. Nessun ruolo, quindi RbacService gli nega tutto anche se un
    // giorno finisse per sbaglio davanti a un service interno
    PORTAL,
    // il programma stesso: automazioni, moduli pubblici, lavori a orario. Nessun ruolo
    SYSTEM
}
