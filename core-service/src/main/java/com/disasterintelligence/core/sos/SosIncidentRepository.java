package com.disasterintelligence.core.sos;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface SosIncidentRepository extends JpaRepository<SosIncident, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select incident from SosIncident incident where incident.id = :id")
    Optional<SosIncident> findByIdForUpdate(@Param("id") UUID id);

    @Query(value = """
            SELECT *
            FROM sos_incidents
            WHERE category = :category
              AND status IN ('SOS_RECEIVED', 'TRIAGED', 'TEAM_DISPATCHED')
              AND affected_count IS NOT NULL
              AND urgency IS NOT NULL
              AND ST_DWithin(
                  location,
                  ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                  :radiusMeters
              )
            ORDER BY ST_Distance(
                location,
                ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
            )
            LIMIT 1
            FOR UPDATE
            """, nativeQuery = true)
    Optional<SosIncident> findOpenNearbyForUpdate(
            @Param("category") String category,
            @Param("longitude") double longitude,
            @Param("latitude") double latitude,
            @Param("radiusMeters") double radiusMeters
    );

    List<SosIncident> findByStatusAndUrgencyAndCreatedAtBefore(
            String status,
            SosUrgency urgency,
            Instant createdAt
    );
}
