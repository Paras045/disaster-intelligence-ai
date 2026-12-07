package com.disasterintelligence.core.sos;

import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;

@Service
public class SosSubmissionService {

    private final UserRepository users;
    private final SosRateLimiter rateLimiter;
    private final SosRateLimitProperties rateLimits;
    private final SosQueuePublisher queue;

    public SosSubmissionService(
            UserRepository users,
            SosRateLimiter rateLimiter,
            SosRateLimitProperties rateLimits,
            SosQueuePublisher queue
    ) {
        this.users = users;
        this.rateLimiter = rateLimiter;
        this.rateLimits = rateLimits;
        this.queue = queue;
    }

    public SosAcceptedResponse submit(SosReportRequest request, Jwt jwt, String remoteAddress) {
        UserAccount reporter = jwt == null ? null : findActiveReporter(jwt.getSubject());
        String rateLimitKey;
        int limit;
        if (reporter == null) {
            if (remoteAddress == null || remoteAddress.isBlank()) {
                throw new IllegalStateException("Client IP address is unavailable");
            }
            rateLimitKey = "ip:" + remoteAddress;
            limit = rateLimits.anonymousPerIpPerMinute();
        } else {
            rateLimitKey = "user:" + reporter.getId();
            limit = rateLimits.authenticatedPerUserPerMinute();
        }

        long retryAfter = rateLimiter.tryAcquire(rateLimitKey, limit);
        if (retryAfter > 0) {
            throw new SosRateLimitExceededException(retryAfter);
        }

        UUID reportId = UUID.randomUUID();
        queue.publish(new SosReportMessage(
                reportId,
                reporter == null ? null : reporter.getId(),
                request.category(),
                request.lat(),
                request.lng(),
                request.peopleInGroup(),
                request.notes(),
                request.phoneNumber(),
                reporter == null
        ));
        return new SosAcceptedResponse(reportId, "ACCEPTED");
    }

    private UserAccount findActiveReporter(String email) {
        return users.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .filter(UserAccount::isEnabled)
                .orElseThrow(SosSubmissionAuthenticationException::new);
    }
}
