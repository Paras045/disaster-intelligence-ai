package com.disasterintelligence.core.sos;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sos.queue")
public record SosQueueProperties(
        String endpoint,
        String region,
        String accessKey,
        String secretKey,
        String queueName,
        String deadLetterQueueName,
        int maxReceiveCount,
        int visibilityTimeoutSeconds,
        long pollDelayMilliseconds,
        boolean consumerEnabled
) {
}
