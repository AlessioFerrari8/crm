package it.northleap.backend.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class AcceptInviteDto {
    @NotBlank
    @Size(max = 128)
    private String token;

    @NotBlank
    @Size(max = 100)
    private String name;

    @NotBlank
    @Size(min = 8, max = 128)
    private String password;
}
