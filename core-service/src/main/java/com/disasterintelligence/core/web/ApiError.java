package com.disasterintelligence.core.web;

import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Map;

public record ApiError(
        Instant timestamp,
        int status,
        String code,
        String message,
        String path,
        Map<String, String> details
) {

    public static ApiError of(
            HttpStatus status,
            String code,
            String message,
            String path,
            Map<String, String> details
    ) {
        return new ApiError(
                Instant.now(),
                status.value(),
                code,
                message,
                path,
                details
        );
    }
}
