package com.disasterintelligence.core.alerts;

import java.time.Instant;
import java.util.UUID;

public record AlertResponse(
        UUID id,
        String title,
        String description,
        String severity,
        String status,
        String alertType,
        Instant issuedAt
) {
    static AlertResponse from(Alert alert) {
        return new AlertResponse(
                alert.getId(),
                alert.getTitle(),
                alert.getDescription(),
                alert.getSeverity(),
                alert.getStatus(),
                alert.getAlertType(),
                alert.getIssuedAt()
        );
    }
}
