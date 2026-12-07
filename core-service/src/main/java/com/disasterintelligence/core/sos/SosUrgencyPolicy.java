package com.disasterintelligence.core.sos;

import org.springframework.stereotype.Component;

@Component
public class SosUrgencyPolicy {

    private final SosUrgencyProperties properties;

    public SosUrgencyPolicy(SosUrgencyProperties properties) {
        this.properties = properties;
    }

    public SosUrgency assess(SosCategory category, long affectedCount) {
        SosUrgency countBased;
        if (affectedCount <= properties.lowMaximumAffectedCount()) {
            countBased = SosUrgency.LOW;
        } else if (affectedCount < properties.criticalMinimumAffectedCount()) {
            countBased = SosUrgency.HIGH;
        } else {
            countBased = SosUrgency.CRITICAL;
        }

        if (!properties.highMinimumCategories().contains(category)) {
            return countBased;
        }
        if (affectedCount >= properties.categoryCriticalMinimumAffectedCount()) {
            return SosUrgency.CRITICAL;
        }
        return countBased == SosUrgency.LOW ? SosUrgency.HIGH : countBased;
    }

    public String escalationReason(
            SosCategory category,
            long previousCount,
            long affectedCount,
            SosUrgency newUrgency
    ) {
        String categoryMinimum = properties.highMinimumCategories().contains(category)
                ? " " + category + " has a HIGH minimum and becomes CRITICAL at "
                        + properties.categoryCriticalMinimumAffectedCount() + " people."
                : "";
        return properties.label()
                + ": affected_count increased from " + previousCount + " to " + affectedCount
                + "; LOW is up to " + properties.lowMaximumAffectedCount()
                + ", HIGH starts at " + properties.highMinimumAffectedCount()
                + ", and CRITICAL starts at "
                + properties.criticalMinimumAffectedCount()
                + "; the resulting urgency is " + newUrgency + "."
                + categoryMinimum;
    }
}
