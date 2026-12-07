package com.disasterintelligence.core.sos;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sos_reports")
public class SosReport {

    @Id
    private UUID id;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "reporter_id")
    private UUID reporterId;

    @Column(name = "report", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "phone_number", length = 32)
    private String phoneNumber;

    @Column(name = "is_unverified")
    private Boolean unverified;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SosReport() {
    }

    public SosReport(
            UUID id,
            UUID incidentId,
            UUID reporterId,
            String notes,
            String phoneNumber,
            boolean unverified
    ) {
        this.id = id;
        this.incidentId = incidentId;
        this.reporterId = reporterId;
        this.notes = notes;
        this.phoneNumber = phoneNumber;
        this.unverified = unverified;
    }

    @PrePersist
    void setCreationTimestamp() {
        createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public UUID getReporterId() {
        return reporterId;
    }

    public String getNotes() {
        return notes;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public Boolean getUnverified() {
        return unverified;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
