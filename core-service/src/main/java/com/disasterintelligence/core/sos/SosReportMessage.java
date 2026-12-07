package com.disasterintelligence.core.sos;

import java.math.BigDecimal;
import java.util.UUID;

public record SosReportMessage(
        UUID reportId,
        UUID reporterId,
        SosCategory category,
        BigDecimal latitude,
        BigDecimal longitude,
        long peopleInGroup,
        String notes,
        String phoneNumber,
        boolean unverified
) {
}
