package com.inventory.manager.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AuthRateLimitFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void enforcesMaxRequestsEvictsExpiredKeysAndCapsTrackedMapSize() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(true, 2, 10, 3, objectMapper);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = postLoginFrom("10.0.0.1");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(postLoginFrom("10.0.0.1"), blockedRes, chain);
        assertThat(blockedRes.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        // Fill remaining capacity up to maxTrackedKeys = 3
        filter.doFilter(postLoginFrom("10.0.0.2"), new MockHttpServletResponse(), chain);
        filter.doFilter(postLoginFrom("10.0.0.3"), new MockHttpServletResponse(), chain);
        assertThat(filter.trackedKeyCount()).isEqualTo(3);

        // 4th distinct IP evicts the oldest window entry rather than locking out new legitimate clients
        MockHttpServletResponse capRes = new MockHttpServletResponse();
        filter.doFilter(postLoginFrom("10.0.0.4"), capRes, chain);
        assertThat(capRes.getStatus()).isEqualTo(200);
        assertThat(filter.trackedKeyCount()).isEqualTo(3);

        // Evicting expired entries frees map slots
        filter.evictExpiredEntries(Instant.now().plusSeconds(15));
        assertThat(filter.trackedKeyCount()).isZero();
    }

    private static MockHttpServletRequest postLoginFrom(String ip) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
        req.setRemoteAddr(ip);
        return req;
    }
}
