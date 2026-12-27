package it.northleap.backend.events;

import java.util.UUID;

// i token dell'utente non valgono più: consumato da SseNotificationHub, che chiude le connessioni già aperte
public record TokensRevoked(UUID userId) { }
