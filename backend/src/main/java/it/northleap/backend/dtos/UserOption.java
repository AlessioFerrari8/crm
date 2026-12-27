package it.northleap.backend.dtos;

import java.util.UUID;

public record UserOption(UUID id, String name, boolean active) {
}
