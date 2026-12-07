package com.disasterintelligence.core.sos;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sos.merge")
public record SosMergeProperties(double radiusMeters) {
}
