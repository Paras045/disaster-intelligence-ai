package com.disasterintelligence.core.shelter;

import java.util.UUID;

public record NearbyShelterResponse(
        UUID id,
        String name,
        String address,
        int capacity,
        int availableBeds,
        UUID managerId,
        double distanceMeters
) {
}
