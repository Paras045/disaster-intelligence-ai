package com.disasterintelligence.core.notifications;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "notifications.sns-ses")
public record SnsSesNotificationProperties(
        boolean enabled,
        String endpoint,
        String region,
        String accessKey,
        String secretKey,
        String topicArn,
        String fromEmail,
        String toEmail
) {
}
