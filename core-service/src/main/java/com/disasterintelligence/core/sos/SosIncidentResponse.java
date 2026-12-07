package com.disasterintelligence.core.sos;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SosIncidentResponse(
        UUID id,
        SosCategory category,
        SosIncidentStatus status,
        SosUrgency urgency,
        long affectedCount,
        double latitude,
        double longitude,
        UUID assignedTeamId,
        List<Report> reports,
        List<StatusChange> statusHistory,
        List<UrgencyChange> urgencyHistory,
        Map<String, Object> analyticsSnapshot
) {

    public record Report(
            UUID id,
            UUID reporterId,
            String phoneNumber,
            Boolean unverified,
            String notes,
            Instant createdAt
    ) {
    }

    public record StatusChange(
            String previousStatus,
            String newStatus,
            UUID changedBy,
            String changedByRole,
            String note,
            Instant changedAt
    ) {
    }

    public record UrgencyChange(
            SosUrgency previousUrgency,
            SosUrgency newUrgency,
            String reason,
            UUID changedBy,
            Instant changedAt
    ) {
    }
}
