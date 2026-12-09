package com.disasterintelligence.core.config;

import com.disasterintelligence.core.sos.SosRateLimiter;
import com.disasterintelligence.core.web.ApiErrorWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class PublicApiRateLimitFilter extends OncePerRequestFilter {

    private final SosRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final int limitPerMinute;

    public PublicApiRateLimitFilter(
            SosRateLimiter rateLimiter,
            ObjectMapper objectMapper,
            @Value("${public-api.rate-limit-per-ip-per-minute:60}")
            int limitPerMinute
    ) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.limitPerMinute = limitPerMinute;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!isPublicApiRequest(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        long retryAfter = rateLimiter.tryAcquire(
                "public:" + request.getRemoteAddr(),
                limitPerMinute
        );
        if (retryAfter > 0) {
            response.setHeader("Retry-After", Long.toString(retryAfter));
            ApiErrorWriter.write(
                    objectMapper,
                    request,
                    response,
                    HttpStatus.TOO_MANY_REQUESTS,
                    "PUBLIC_RATE_LIMITED",
                    "Public API rate limit exceeded"
            );
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isPublicApiRequest(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        if ("GET".equals(method)) {
            return path.startsWith("/api/analytics/")
                    || path.equals("/api/alerts")
                    || path.equals("/api/shelters/nearby")
                    || path.equals("/api/public/incidents/map");
        }
        return "POST".equals(method)
                && (path.equals("/sos")
                || path.equals("/api/sos")
                || path.equals("/api/public/check-ins")
                || path.equals("/api/public/check-ins/lookup")
                || path.equals("/api/public/uploads"));
    }
}
