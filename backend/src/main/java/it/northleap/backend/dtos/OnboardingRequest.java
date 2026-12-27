package it.northleap.backend.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OnboardingRequest(
    @NotBlank(message = "Workspace name required")
    @Size(max = 100, message = "Workspace name too long")
    String workspaceName,

    @NotBlank(message = "Name required")
    @Size(max = 100, message = "Name too long")
    String name,

    @NotBlank(message = "Email required")
    @Email(message = "Email format not valid")
    @Size(max = 254, message = "Email too long")
    String email,

    // stesso minimo di AcceptInviteDto - l'account owner (il piu' privilegiato del sistema)
    // non deve poter nascere con una password piu' debole di un invito qualsiasi
    @NotBlank(message = "Password required")
    @Size(min = 8, max = 128, message = "Password must be 8-128 characters")
    String password,
    // serve solo se il server ha APP_SETUP_TOKEN
    @Size(max = 200, message = "Setup token too long")
    String setupToken
) {
}
