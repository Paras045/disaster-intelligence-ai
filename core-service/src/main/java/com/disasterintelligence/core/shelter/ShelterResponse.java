package com.disasterintelligence.core.shelter;

import java.util.UUID;

public record ShelterResponse(
        UUID id,
        String name,
        String address,
        double latitude,
        double longitude,
        int capacity,
        int availableBeds,
        UUID managerId,
        Integer foodPacketsCurrent,
        Integer foodPacketsCapacity,
        Integer medicalKitsCurrent,
        Integer medicalKitsCapacity
) {
}
