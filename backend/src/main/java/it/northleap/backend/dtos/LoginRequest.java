package it.northleap.backend.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
    @NotBlank(message = "Email required")
    @Email(message = "Email format not valid")
    @Size(max = 254, message = "Email too long")
    String email,

    // il tetto evita di far lavorare bcrypt su stringhe enormi, non è la policy
    @NotBlank(message = "Password required")
    @Size(max = 200, message = "Password too long")
    String password
) {
}
