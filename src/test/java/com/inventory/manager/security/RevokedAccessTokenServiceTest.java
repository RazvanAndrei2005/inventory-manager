package com.inventory.manager.security;

import com.inventory.manager.entity.RevokedAccessToken;
import com.inventory.manager.entity.Role;
import com.inventory.manager.entity.User;
import com.inventory.manager.repository.RevokedAccessTokenRepository;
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
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RevokedAccessTokenServiceTest {

    private JwtTokenProvider jwtTokenProvider;
    private RevokedAccessTokenRepository revokedAccessTokenRepository;
    private Map<String, RevokedAccessToken> persistedStore;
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

        persistedStore = new ConcurrentHashMap<>();
        revokedAccessTokenRepository = mock(RevokedAccessTokenRepository.class);
        when(revokedAccessTokenRepository.save(any(RevokedAccessToken.class))).thenAnswer(inv -> {
            RevokedAccessToken entity = inv.getArgument(0);
            persistedStore.put(entity.getTokenKey(), entity);
            return entity;
        });
        when(revokedAccessTokenRepository.findById(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return Optional.ofNullable(persistedStore.get(key));
        });
        when(revokedAccessTokenRepository.deleteExpired(any(Instant.class))).thenAnswer(inv -> {
            Instant cutoff = inv.getArgument(0);
            int before = persistedStore.size();
            persistedStore.entrySet().removeIf(e -> !e.getValue().getExpiresAt().isAfter(cutoff));
            return before - persistedStore.size();
        });
        doAnswer(inv -> {
            persistedStore.clear();
            return null;
        }).when(revokedAccessTokenRepository).deleteAll();

        revokedAccessTokenService = new RevokedAccessTokenService(jwtTokenProvider, revokedAccessTokenRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void revokeToken_blocksAuthenticationAcrossCacheColdStart_andEvictsAfterExpiry() throws Exception {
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
        assertThat(persistedStore).hasSize(1);

        // Simulate a container restart / cold replica with an empty in-memory cache
        revokedAccessTokenService.clearCacheOnly();
        assertThat(revokedAccessTokenService.isRevoked(token)).isTrue();

        MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/api/users/me");
        req2.addHeader("Authorization", "Bearer " + token);
        filter.doFilter(req2, new MockHttpServletResponse(), mock(FilterChain.class));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        revokedAccessTokenService.evictExpired(Instant.now().plusSeconds(1000));
        assertThat(persistedStore).isEmpty();
        assertThat(revokedAccessTokenService.isRevoked(token)).isFalse();
    }
}
