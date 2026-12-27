package it.northleap.backend.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ChangePasswordDto {
    @NotBlank
    @Size(max = 200)
    private String currentPassword;

    // la robustezza la verifica PasswordPolicy nel service (messaggio puntuale sulle regole mancanti)
    @NotBlank
    @Size(max = 128)
    private String newPassword;
}
