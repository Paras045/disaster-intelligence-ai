package com.disasterintelligence.core.sos;

import com.disasterintelligence.core.user.UserRole;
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
@Table(name = "incident_status_history")
public class IncidentStatusHistory {

    @Id
    private UUID id;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "previous_status", length = 32)
    private String previousStatus;

    @Column(name = "new_status", nullable = false, length = 32)
    private String newStatus;

    @Column(name = "changed_by", nullable = false)
    private UUID changedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "changed_by_role", length = 32)
    private UserRole changedByRole;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    protected IncidentStatusHistory() {
    }

    public IncidentStatusHistory(
            UUID incidentId,
            SosIncidentStatus previousStatus,
            SosIncidentStatus newStatus,
            UUID changedBy,
            UserRole changedByRole,
            String note
    ) {
        id = UUID.randomUUID();
        this.incidentId = incidentId;
        this.previousStatus = previousStatus.name();
        this.newStatus = newStatus.name();
        this.changedBy = changedBy;
        this.changedByRole = changedByRole;
        this.note = note;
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

    public String getPreviousStatus() {
        return previousStatus;
    }

    public String getNewStatus() {
        return newStatus;
    }

    public UUID getChangedBy() {
        return changedBy;
    }

    public UserRole getChangedByRole() {
        return changedByRole;
    }

    public String getNote() {
        return note;
    }

    public Instant getChangedAt() {
        return changedAt;
    }
}
