package com.inventory.manager.security;

import com.inventory.manager.entity.RevokedAccessToken;
import com.inventory.manager.repository.RevokedAccessTokenRepository;
import io.jsonwebtoken.Claims;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks logged-out JWT access tokens until their natural expiration in both a
 * bounded in-memory cache and PostgreSQL ({@code revoked_access_tokens}) so
 * {@code POST /api/auth/logout} invalidates bearer tokens immediately and durably
 * across container restarts and replicas.
 */
@Service
public class RevokedAccessTokenService {

    private static final int MAX_ENTRIES = 50_000;

    private final JwtTokenProvider jwtTokenProvider;
    private final RevokedAccessTokenRepository revokedAccessTokenRepository;
    private final ConcurrentHashMap<String, Instant> revokedTokens = new ConcurrentHashMap<>();

    public RevokedAccessTokenService(JwtTokenProvider jwtTokenProvider,
                                     RevokedAccessTokenRepository revokedAccessTokenRepository) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.revokedAccessTokenRepository = revokedAccessTokenRepository;
    }

    @Transactional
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
            String key = revocationKey(claims, rawToken);
            revokedAccessTokenRepository.save(new RevokedAccessToken(key, expiresAt));
            cacheRevocation(key, expiresAt, now);
        } catch (Exception ignored) {
            // Invalid or already-expired access token requires no revocation entry
        }
    }

    @Transactional(readOnly = true)
    public boolean isRevoked(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }
        try {
            Claims claims = jwtTokenProvider.parseClaims(rawToken);
            String key = revocationKey(claims, rawToken);
            Instant now = Instant.now();

            Instant cachedExpiry = revokedTokens.get(key);
            if (cachedExpiry != null) {
                if (cachedExpiry.isAfter(now)) {
                    return true;
                }
                revokedTokens.remove(key, cachedExpiry);
            }

            Optional<RevokedAccessToken> persisted = revokedAccessTokenRepository.findById(key);
            if (persisted.isPresent() && persisted.get().getExpiresAt().isAfter(now)) {
                cacheRevocation(key, persisted.get().getExpiresAt(), now);
                return true;
            }
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    @Scheduled(fixedRateString = "${app.jwt.revocation-cleanup-ms:60000}")
    @Transactional
    public void evictExpiredTokens() {
        evictExpired(Instant.now());
    }

    @Transactional
    public void clearAll() {
        revokedTokens.clear();
        revokedAccessTokenRepository.deleteAll();
    }

    void clearCacheOnly() {
        revokedTokens.clear();
    }

    void evictExpired(Instant now) {
        evictExpiredFromCache(now);
        revokedAccessTokenRepository.deleteExpired(now);
    }

    private void cacheRevocation(String key, Instant expiresAt, Instant now) {
        if (!revokedTokens.containsKey(key) && revokedTokens.size() >= MAX_ENTRIES) {
            evictExpiredFromCache(now);
            if (revokedTokens.size() >= MAX_ENTRIES) {
                revokedTokens.entrySet().stream()
                        .min(Comparator.comparing(Map.Entry::getValue))
                        .ifPresent(oldest -> revokedTokens.remove(oldest.getKey(), oldest.getValue()));
            }
        }
        revokedTokens.put(key, expiresAt);
    }

    private void evictExpiredFromCache(Instant now) {
        revokedTokens.entrySet().removeIf(entry -> !entry.getValue().isAfter(now));
    }

    private static String revocationKey(Claims claims, String rawToken) {
        String jti = claims.getId();
        if (jti != null && !jti.isBlank() && jti.length() <= 128) {
            return jti;
        }
        return sha256Hex(rawToken);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
