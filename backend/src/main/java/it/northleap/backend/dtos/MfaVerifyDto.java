package it.northleap.backend.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// il login a due passi: uno dei due fra code e recoveryCode
public record MfaVerifyDto(@NotBlank @Size(max = 2000) String mfaToken, @Size(max = 10) String code, @Size(max = 64) String recoveryCode) {
}
