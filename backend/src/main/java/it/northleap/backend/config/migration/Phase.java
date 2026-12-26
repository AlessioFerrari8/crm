package it.northleap.backend.config.migration;

// prima o dopo i seeder. Sul database vuoto le due fasi girano lo stesso, e non devono trovare niente da fare
public enum Phase {
    BEFORE_SEED,
    AFTER_SEED
}
