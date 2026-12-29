package app.crm.dtos;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// solo quello che cambia
public record UpdateNoteDto(@Size(max = 4000) @Pattern(regexp = "(?s).*\\S.*") String body, Boolean customerVisible) {
}
