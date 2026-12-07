package com.disasterintelligence.core.river;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface RiverStationRepository extends JpaRepository<RiverStation, UUID> {

    Optional<RiverStation> findByName(String name);

    @Query(value = """
            SELECT station.id AS stationId,
                   station.name AS stationName,
                   ST_Distance(
                       station.location,
                       ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
                   ) AS distanceMeters
            FROM river_stations station
            ORDER BY station.location <->
                     ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
            LIMIT 1
            """, nativeQuery = true)
    Optional<NearestRiverStation> findNearest(
            @Param("longitude") double longitude,
            @Param("latitude") double latitude
    );
}
