package app.crm.services.today;

// Un passo di "Primi passi": si spunta da solo dai dati veri. Il testo sta nei dizionari del frontend, today.step.<key>
public interface FirstStep {

    String key();

    int order();

    boolean done();

    String route();

    // false = questa azienda non usa la cosa di cui parla, il passo non si mostra
    default boolean needed() {
        return true;
    }

    // true = la pagina a cui porta si apre solo al titolare
    default boolean ownerOnly() {
        return false;
    }
}
