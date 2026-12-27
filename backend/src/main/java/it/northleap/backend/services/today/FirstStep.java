package it.northleap.backend.services.today;

// Un passo di "Primi passi": si spunta da solo dai dati veri. Il testo sta nei dizionari del frontend, today.step.<key>
public interface FirstStep {

    String key();

    int order();

    boolean done();

    String route();
}
