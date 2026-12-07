package com.disasterintelligence.core.shelter;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShelterRepository extends JpaRepository<Shelter, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select shelter from Shelter shelter where shelter.id = :id")
    Optional<Shelter> findByIdForUpdate(@Param("id") UUID id);

    @Query(value = """
            SELECT s.id,
                   s.name,
                   s.address,
                   s.capacity,
                   s.available_beds AS "availableBeds",
                   s.manager_id AS "managerId",
                   ST_Distance(
                       s.location,
                       ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
                   ) AS "distanceMeters"
            FROM shelters s
            WHERE s.available_beds > 0
              AND ST_DWithin(
                  s.location,
                  ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                  :radiusMeters
              )
            ORDER BY "distanceMeters"
            """, nativeQuery = true)
    List<NearbyShelterProjection> findNearbyWithOpenBeds(
            @Param("latitude") double latitude,
            @Param("longitude") double longitude,
            @Param("radiusMeters") double radiusMeters
    );
}
