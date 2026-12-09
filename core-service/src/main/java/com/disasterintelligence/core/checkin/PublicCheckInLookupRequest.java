package com.disasterintelligence.core.checkin;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PublicCheckInLookupRequest(
        UUID referenceId,
        @Size(max = 160) String name,
        @NotNull @Size(max = 32)
        @Pattern(regexp = "^\\+?[0-9][0-9() .-]{5,30}$")
        String phoneNumber
) {

    @AssertTrue(message = "Provide either a check-in reference or an exact name")
    public boolean isLookupIdentifierValid() {
        boolean hasReference = referenceId != null;
        boolean hasName = name != null && !name.isBlank();
        return hasReference != hasName;
    }
}
