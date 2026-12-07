package com.disasterintelligence.core.sos;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record SosUrgencyUpdateRequest(
        @NotNull SosUrgency urgency,
        @NotBlank @Size(max = 1000) String reason
) {
}
