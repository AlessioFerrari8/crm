package app.crm.dtos;

import jakarta.validation.constraints.NotNull;

public record UpdateFileDto(@NotNull Boolean customerVisible) {
}
