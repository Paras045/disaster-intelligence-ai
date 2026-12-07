package com.disasterintelligence.core.analytics;

public class AnalyticsServiceUnavailableException extends RuntimeException {

    public AnalyticsServiceUnavailableException(Throwable cause) {
        super("Analytics service request failed", cause);
    }
}
