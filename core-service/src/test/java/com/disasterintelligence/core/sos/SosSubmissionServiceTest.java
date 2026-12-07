package com.disasterintelligence.core.sos;

import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SosSubmissionServiceTest {

    @Mock
    private UserRepository users;

    @Mock
    private SosQueuePublisher queue;

    @Test
    void anonymousSubmissionIsQueuedAsUnverified() {
        SosRateLimitProperties rateLimits = new SosRateLimitProperties(10, 5, 60);
        SosSubmissionService service = service(new SosRateLimiter(
                rateLimits,
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
        ), rateLimits);

        SosAcceptedResponse response = service.submit(request(), null, "192.0.2.2");

        ArgumentCaptor<SosReportMessage> message =
                ArgumentCaptor.forClass(SosReportMessage.class);
        verify(queue).publish(message.capture());
        assertNotNull(response.reportId());
        assertEquals("ACCEPTED", response.status());
        assertNull(message.getValue().reporterId());
        assertTrue(message.getValue().unverified());
        assertEquals("+15551234567", message.getValue().phoneNumber());
    }

    @Test
    void authenticatedUserUsesPerUserLimit() {
        UserAccount user = new UserAccount(
                "citizen@example.test",
                "test-hash",
                UserRole.CITIZEN
        );
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        SosRateLimitProperties rateLimits = new SosRateLimitProperties(10, 2, 60);
        SosSubmissionService service = service(new SosRateLimiter(
                rateLimits,
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
        ), rateLimits);
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject(user.getEmail())
                .build();

        service.submit(request(), jwt, "192.0.2.2");
        service.submit(request(), jwt, "192.0.2.2");

        SosRateLimitExceededException exception = assertThrows(
                SosRateLimitExceededException.class,
                () -> service.submit(request(), jwt, "198.51.100.10")
        );
        assertEquals(60, exception.retryAfterSeconds());
        verify(queue, times(2)).publish(org.mockito.ArgumentMatchers.any());
    }

    private SosSubmissionService service(
            SosRateLimiter limiter,
            SosRateLimitProperties rateLimits
    ) {
        return new SosSubmissionService(
                users,
                limiter,
                rateLimits,
                queue
        );
    }

    private SosReportRequest request() {
        return new SosReportRequest(
                SosCategory.MEDICAL,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                1L,
                null,
                "+15551234567"
        );
    }
}
