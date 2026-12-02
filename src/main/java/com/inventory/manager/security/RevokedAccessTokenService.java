package com.inventory.manager.security;

import io.jsonwebtoken.Claims;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks logged-out JWT access tokens until their natural expiration so
 * {@code POST /api/auth/logout} invalidates bearer tokens immediately.
 */
@Service
public class RevokedAccessTokenService {

    private static final int MAX_ENTRIES = 50_000;

    private final JwtTokenProvider jwtTokenProvider;
    private final ConcurrentHashMap<String, Instant> revokedTokens = new ConcurrentHashMap<>();

    public RevokedAccessTokenService(JwtTokenProvider jwtTokenProvider) {
        this.jwtTokenProvider = jwtTokenProvider;
    }

    public void revokeToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        try {
            Claims claims = jwtTokenProvider.parseClaims(rawToken);
            Instant expiresAt = claims.getExpiration().toInstant();
            Instant now = Instant.now();
            if (!expiresAt.isAfter(now)) {
                return;
            }
            if (revokedTokens.size() >= MAX_ENTRIES) {
                evictExpired(now);
                if (revokedTokens.size() >= MAX_ENTRIES) {
                    return;
                }
            }
            revokedTokens.put(revocationKey(claims, rawToken), expiresAt);
        } catch (Exception ignored) {
            // Invalid or already-expired access token requires no revocation entry
        }
    }

    public boolean isRevoked(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }
        try {
            Claims claims = jwtTokenProvider.parseClaims(rawToken);
            String key = revocationKey(claims, rawToken);
            Instant expiresAt = revokedTokens.get(key);
            if (expiresAt == null) {
                return false;
            }
            if (!expiresAt.isAfter(Instant.now())) {
                revokedTokens.remove(key, expiresAt);
                return false;
            }
            return true;
        } catch (Exception e) {
            return true;
        }
    }

    @Scheduled(fixedRateString = "${app.jwt.revocation-cleanup-ms:60000}")
    public void evictExpiredTokens() {
        evictExpired(Instant.now());
    }

    public void clearAll() {
        revokedTokens.clear();
    }

    void evictExpired(Instant now) {
        revokedTokens.entrySet().removeIf(entry -> !entry.getValue().isAfter(now));
    }

    private static String revocationKey(Claims claims, String rawToken) {
        String jti = claims.getId();
        return (jti != null && !jti.isBlank()) ? jti : rawToken;
    }
}
