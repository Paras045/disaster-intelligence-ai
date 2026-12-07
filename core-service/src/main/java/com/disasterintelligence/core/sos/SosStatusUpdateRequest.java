package com.disasterintelligence.core.sos;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record SosStatusUpdateRequest(
        @NotNull SosIncidentStatus status,
        UUID assignedTeamId,
        @Size(max = 1000) String note
) {
}
