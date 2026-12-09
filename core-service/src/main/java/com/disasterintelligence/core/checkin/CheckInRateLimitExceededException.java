package com.disasterintelligence.core.checkin;

public class CheckInRateLimitExceededException extends RuntimeException {

    private final long retryAfterSeconds;

    public CheckInRateLimitExceededException(long retryAfterSeconds) {
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
