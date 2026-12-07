package com.disasterintelligence.core.river;

import java.util.UUID;

public interface NearestRiverStation {
    UUID getStationId();

    String getStationName();

    double getDistanceMeters();
}
