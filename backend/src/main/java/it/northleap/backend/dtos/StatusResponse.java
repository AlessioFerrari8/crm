package it.northleap.backend.dtos;

public record StatusResponse(
    boolean onboarded,
    // true solo se il workspace esiste già e REGISTRATION_ENABLED è acceso
    boolean registrationOpen,
    // true se l'onboarding deve chiedere anche il token di configurazione (APP_SETUP_TOKEN)
    boolean setupTokenRequired
) {
}
