package com.disasterintelligence.core.sos;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.Set;

@Validated
@ConfigurationProperties(prefix = "sos.urgency")
public record SosUrgencyProperties(
        String label,
        long lowMaximumAffectedCount,
        long highMinimumAffectedCount,
        long criticalMinimumAffectedCount,
        long categoryCriticalMinimumAffectedCount,
        Set<SosCategory> highMinimumCategories
) {
}
