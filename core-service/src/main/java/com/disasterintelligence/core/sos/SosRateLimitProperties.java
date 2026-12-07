package com.disasterintelligence.core.sos;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "sos.rate-limit")
public record SosRateLimitProperties(
        int anonymousPerIpPerMinute,
        int authenticatedPerUserPerMinute,
        long windowSeconds
) {
}
