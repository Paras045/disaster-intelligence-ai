package com.disasterintelligence.core.checkin;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PublicCheckInLookupResponse(
        boolean found,
        String shelterName,
        Instant checkedInAt
) {
}
