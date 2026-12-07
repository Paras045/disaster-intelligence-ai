package com.disasterintelligence.core.sos;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "incident_urgency_history")
public class IncidentUrgencyHistory {

    @Id
    private UUID id;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_urgency", nullable = false, length = 16)
    private SosUrgency previousUrgency;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_urgency", nullable = false, length = 16)
    private SosUrgency newUrgency;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "changed_by")
    private UUID changedBy;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    protected IncidentUrgencyHistory() {
    }

    public IncidentUrgencyHistory(
            UUID incidentId,
            SosUrgency previousUrgency,
            SosUrgency newUrgency,
            String reason,
            UUID changedBy
    ) {
        id = UUID.randomUUID();
        this.incidentId = incidentId;
        this.previousUrgency = previousUrgency;
        this.newUrgency = newUrgency;
        this.reason = reason;
        this.changedBy = changedBy;
    }

    @PrePersist
    void setChangedTimestamp() {
        changedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public SosUrgency getPreviousUrgency() {
        return previousUrgency;
    }

    public SosUrgency getNewUrgency() {
        return newUrgency;
    }

    public String getReason() {
        return reason;
    }

    public UUID getChangedBy() {
        return changedBy;
    }

    public Instant getChangedAt() {
        return changedAt;
    }
}
