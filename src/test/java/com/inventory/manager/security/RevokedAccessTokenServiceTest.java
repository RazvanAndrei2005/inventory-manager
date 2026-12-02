package com.inventory.manager.security;

import com.inventory.manager.entity.Role;
import com.inventory.manager.entity.User;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RevokedAccessTokenServiceTest {

    private JwtTokenProvider jwtTokenProvider;
    private RevokedAccessTokenService revokedAccessTokenService;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider();
        ReflectionTestUtils.setField(
                jwtTokenProvider,
                "jwtSecret",
                "dGVzdC1zZWNyZXQta2V5LWZvci1qd3QtdG9rZW4tdGVzdGluZy1vbmx5LTEyMzQ1Njc4OTA="
        );
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtExpirationInMs", 900_000L);
        revokedAccessTokenService = new RevokedAccessTokenService(jwtTokenProvider);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void revokeToken_blocksAuthenticationInJwtFilter_andEvictsAfterExpiry() throws Exception {
        String token = jwtTokenProvider.generateTokenFromUsername("alice");
        assertThat(jwtTokenProvider.getTokenId(token)).isNotBlank();
        assertThat(revokedAccessTokenService.isRevoked(token)).isFalse();

        UserDetailsService userDetailsService = mock(UserDetailsService.class);
        when(userDetailsService.loadUserByUsername("alice"))
                .thenReturn(new CustomUserDetails(new User(1L, "alice", "a@test.com", "pw", Role.ROLE_USER, true)));
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(
                jwtTokenProvider, userDetailsService, revokedAccessTokenService);

        MockHttpServletRequest req1 = new MockHttpServletRequest("GET", "/api/users/me");
        req1.addHeader("Authorization", "Bearer " + token);
        filter.doFilter(req1, new MockHttpServletResponse(), mock(FilterChain.class));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();

        SecurityContextHolder.clearContext();
        revokedAccessTokenService.revokeToken(token);
        assertThat(revokedAccessTokenService.isRevoked(token)).isTrue();

        MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/api/users/me");
        req2.addHeader("Authorization", "Bearer " + token);
        filter.doFilter(req2, new MockHttpServletResponse(), mock(FilterChain.class));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        revokedAccessTokenService.evictExpired(Instant.now().plusSeconds(1000));
        assertThat(revokedAccessTokenService.isRevoked(token)).isFalse();
    }
}
