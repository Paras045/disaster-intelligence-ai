package com.disasterintelligence.core.sos;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "sos_incidents")
public class SosIncident {

    @Id
    private UUID id;

    @Column(name = "reporter_id")
    private UUID reporterId;

    @Column(name = "incident_type", nullable = false, length = 80)
    private String incidentType;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(length = 32, nullable = false)
    private String status;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point, 4326)")
    private Point location;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private SosCategory category;

    @Column(name = "affected_count")
    private Long affectedCount;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private SosUrgency urgency;

    @Column(name = "assigned_team_id")
    private UUID assignedTeamId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "analytics_snapshot", columnDefinition = "jsonb")
    private Map<String, Object> analyticsSnapshot;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SosIncident() {
    }

    public SosIncident(
            UUID reporterId,
            SosCategory category,
            String description,
            Point location,
            long affectedCount,
            SosUrgency urgency
    ) {
        id = UUID.randomUUID();
        this.reporterId = reporterId;
        this.incidentType = category.name();
        this.category = category;
        this.description = description;
        this.location = location;
        this.affectedCount = affectedCount;
        this.urgency = urgency;
        this.status = SosIncidentStatus.SOS_RECEIVED.name();
    }

    public void addAffectedPeople(long people) {
        affectedCount = Math.addExact(affectedCount, people);
    }

    public void setUrgency(SosUrgency urgency) {
        this.urgency = urgency;
    }

    public void transitionTo(SosIncidentStatus status) {
        this.status = status.name();
    }

    public void assignTeam(UUID assignedTeamId) {
        this.assignedTeamId = assignedTeamId;
    }

    public void setAnalyticsSnapshot(Map<String, Object> analyticsSnapshot) {
        this.analyticsSnapshot = analyticsSnapshot;
    }

    @PrePersist
    void setCreationTimestamps() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void updateTimestamp() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getReporterId() {
        return reporterId;
    }

    public SosCategory getCategory() {
        return category;
    }

    public String getDescription() {
        return description;
    }

    public SosIncidentStatus getStatus() {
        return SosIncidentStatus.valueOf(status);
    }

    public Point getLocation() {
        return location;
    }

    public Long getAffectedCount() {
        return affectedCount;
    }

    public SosUrgency getUrgency() {
        return urgency;
    }

    public UUID getAssignedTeamId() {
        return assignedTeamId;
    }

    public Map<String, Object> getAnalyticsSnapshot() {
        return analyticsSnapshot;
    }
}
