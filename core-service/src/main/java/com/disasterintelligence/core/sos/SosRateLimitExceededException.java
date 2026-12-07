package com.disasterintelligence.core.sos;

public class SosRateLimitExceededException extends RuntimeException {

    private final long retryAfterSeconds;

    public SosRateLimitExceededException(long retryAfterSeconds) {
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
