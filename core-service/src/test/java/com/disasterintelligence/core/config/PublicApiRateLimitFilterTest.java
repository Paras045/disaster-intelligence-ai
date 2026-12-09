package com.disasterintelligence.core.config;

import com.disasterintelligence.core.sos.SosRateLimiter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicApiRateLimitFilterTest {

    @Mock
    private SosRateLimiter rateLimiter;

    private PublicApiRateLimitFilter filter;

    @BeforeEach
    void setUp() {
        filter = new PublicApiRateLimitFilter(
                rateLimiter,
                new ObjectMapper().findAndRegisterModules(),
                4
        );
    }

    @Test
    void checkInLookupUsesThePublicPerIpLimit() throws Exception {
        MockHttpServletRequest request = lookupRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean continued = new AtomicBoolean();
        when(rateLimiter.tryAcquire("public:203.0.113.7", 4)).thenReturn(0L);

        filter.doFilter(request, response, (servletRequest, servletResponse) ->
                continued.set(true));

        assertThat(continued).isTrue();
        verify(rateLimiter).tryAcquire("public:203.0.113.7", 4);
    }

    @Test
    void rateLimitedCheckInLookupReturns429AndRetryAfter() throws Exception {
        MockHttpServletRequest request = lookupRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean continued = new AtomicBoolean();
        when(rateLimiter.tryAcquire("public:203.0.113.7", 4)).thenReturn(23L);

        filter.doFilter(request, response, (servletRequest, servletResponse) ->
                continued.set(true));

        JsonNode error = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("23");
        assertThat(error.path("code").asText()).isEqualTo("PUBLIC_RATE_LIMITED");
        assertThat(continued).isFalse();
    }

    private MockHttpServletRequest lookupRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST",
                "/api/public/check-ins/lookup"
        );
        request.setRemoteAddr("203.0.113.7");
        return request;
    }
}
