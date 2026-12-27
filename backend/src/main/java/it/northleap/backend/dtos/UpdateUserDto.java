package it.northleap.backend.dtos;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Getter
@Setter
@NoArgsConstructor
public class UpdateUserDto {
    @Size(max = 100)
    private String name;
    private Boolean isActive;
    @Size(max = 20)
    private List<@NotBlank @Size(max = 64) String> roleKeys;
}
