package com.disasterintelligence.core.alerts;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "alerts")
public class Alert {

    public static final String ACTIVE = "ACTIVE";
    public static final String CLEARED = "CLEARED";

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, length = 32)
    private String severity;

    @Column(nullable = false, length = 32)
    private String status;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point, 4326)")
    private Point location;

    @Column(name = "issued_by")
    private UUID issuedBy;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "alert_type", length = 64)
    private String alertType;

    @Column(name = "dedupe_key", length = 255)
    private String dedupeKey;

    protected Alert() {
    }

    public Alert(
            AlertType alertType,
            String dedupeKey,
            String title,
            String description,
            String severity,
            Point location,
            Instant issuedAt
    ) {
        this.id = UUID.randomUUID();
        this.alertType = alertType.name();
        this.dedupeKey = dedupeKey;
        this.title = title;
        this.description = description;
        this.severity = severity;
        this.status = ACTIVE;
        this.location = location;
        this.issuedAt = issuedAt;
    }

    public void clear() {
        status = CLEARED;
    }

    public void updateTrigger(
            String dedupeKey,
            String title,
            String description,
            String severity
    ) {
        this.dedupeKey = dedupeKey;
        this.title = title;
        this.description = description;
        this.severity = severity;
    }

    public String getTitle() {
        return title;
    }

    public UUID getId() {
        return id;
    }

    public String getDescription() {
        return description;
    }

    public String getSeverity() {
        return severity;
    }

    public String getStatus() {
        return status;
    }

    public String getAlertType() {
        return alertType;
    }

    public String getDedupeKey() {
        return dedupeKey;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }
}
