package com.disasterintelligence.core.shelter;

import java.util.UUID;

public interface NearbyShelterProjection {

    UUID getId();

    String getName();

    String getAddress();

    int getCapacity();

    int getAvailableBeds();

    UUID getManagerId();

    double getDistanceMeters();
}
