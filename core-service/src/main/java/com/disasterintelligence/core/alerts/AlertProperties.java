package com.disasterintelligence.core.alerts;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "alerts")
public record AlertProperties(
        double lowStockThreshold,
        Duration criticalUnacknowledgedAfter
) {
}
