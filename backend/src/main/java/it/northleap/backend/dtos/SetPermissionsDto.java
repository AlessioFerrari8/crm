package it.northleap.backend.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
public class SetPermissionsDto {
    @NotNull
    @Size(max = 500)
    @Valid
    private List<PermissionItemDto> permissions;
}
