package com.disasterintelligence.core.alerts;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AlertRepository extends JpaRepository<Alert, UUID> {

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO alerts (
                id, title, description, severity, status, location,
                issued_by, issued_at, alert_type, dedupe_key
            )
            VALUES (
                :id, :title, :description, :severity, 'ACTIVE',
                ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                NULL, :issuedAt, :alertType, :dedupeKey
            )
            ON CONFLICT (dedupe_key)
                WHERE status = 'ACTIVE' AND dedupe_key IS NOT NULL
                DO NOTHING
            """, nativeQuery = true)
    int insertActiveIfAbsent(
            @Param("id") UUID id,
            @Param("title") String title,
            @Param("description") String description,
            @Param("severity") String severity,
            @Param("longitude") double longitude,
            @Param("latitude") double latitude,
            @Param("issuedAt") Instant issuedAt,
            @Param("alertType") String alertType,
            @Param("dedupeKey") String dedupeKey
    );

    List<Alert> findByAlertTypeAndStatus(String alertType, String status);

    java.util.Optional<Alert> findByDedupeKeyAndStatus(
            String dedupeKey,
            String status
    );

    List<Alert> findByStatusOrderByIssuedAtDesc(String status);
}
