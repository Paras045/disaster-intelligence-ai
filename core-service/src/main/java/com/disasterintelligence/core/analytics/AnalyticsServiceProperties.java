package com.disasterintelligence.core.analytics;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "analytics-service")
public record AnalyticsServiceProperties(
        String baseUrl,
        Duration connectTimeout,
        Duration readTimeout
) {
}
