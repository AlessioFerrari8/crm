package it.northleap.backend.dtos;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Getter
@Setter
@NoArgsConstructor
public class CreateApiKeyDto {
    @NotBlank
    @Size(max = 100)
    private String name;

    @Size(max = 64)
    private String roleKey;

    // la scrittura via MCP si chiede in modo esplicito
    private boolean mcpWrite;
}
