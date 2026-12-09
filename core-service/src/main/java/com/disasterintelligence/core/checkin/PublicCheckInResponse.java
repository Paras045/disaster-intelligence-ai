package com.disasterintelligence.core.checkin;

import java.time.Instant;
import java.util.UUID;

public record PublicCheckInResponse(
        UUID referenceId,
        String status,
        Instant checkedInAt
) {
    static PublicCheckInResponse from(CheckIn checkIn) {
        return new PublicCheckInResponse(
                checkIn.getId(),
                checkIn.getStatus(),
                checkIn.getCheckedInAt()
        );
    }
}
