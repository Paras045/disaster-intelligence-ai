package com.disasterintelligence.core.alerts;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "trigger_history")
public class TriggerHistory {

    @Id
    private UUID id;

    @Column(name = "subject_type", nullable = false, length = 32)
    private String subjectType;

    @Column(name = "subject_id", nullable = false, length = 255)
    private String subjectId;

    @Column(nullable = false, length = 16)
    private String hazard;

    @Column(name = "trigger_level", nullable = false, length = 24)
    private String triggerLevel;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reason_values", nullable = false, columnDefinition = "jsonb")
    private JsonNode reasonValues;

    @Column(name = "computed_at", nullable = false, updatable = false)
    private Instant computedAt;

    protected TriggerHistory() {
    }

    public TriggerHistory(
            String subjectType,
            String subjectId,
            String hazard,
            String triggerLevel,
            JsonNode reasonValues,
            Instant computedAt
    ) {
        this.id = UUID.randomUUID();
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.hazard = hazard;
        this.triggerLevel = triggerLevel;
        this.reasonValues = reasonValues;
        this.computedAt = computedAt;
    }

    public String getTriggerLevel() {
        return triggerLevel;
    }

    public String getHazard() {
        return hazard;
    }

    public Instant getComputedAt() {
        return computedAt;
    }

    boolean subjectMatches(String type, String id, String hazardValue) {
        return subjectType.equals(type)
                && subjectId.equals(id)
                && hazard.equals(hazardValue);
    }
}
