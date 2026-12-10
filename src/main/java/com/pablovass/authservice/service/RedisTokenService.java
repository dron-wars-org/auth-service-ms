package com.pablovass.authservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Stores refresh tokens in Redis as SHA-256 hashes.
 * The raw token is returned to the client and is never used as a key or a value.
 * The key prefix separates prod and develop on the shared instance.
 */
@Service
public class RedisTokenService {

    private final RedisTemplate<String, String> redisTemplate;

    @Value("${jwt.refresh-token-expiration}")
    private Long refreshTokenExpiration;

    @Value("${dron.redis.key-prefix:}")
    private String keyPrefix;

    public RedisTokenService(RedisTemplate<String, String> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * Creates an opaque refresh token and stores only its hash.
     *
     * @param userId user id
     * @return raw refresh token for the client
     */
    public String generateAndStoreRefreshToken(Long userId) {
        String refreshToken = UUID.randomUUID().toString();
        String hash = hashToken(refreshToken);
        String userKey = userKey(userId);
        String tokenKey = tokenKey(hash);

        redisTemplate.opsForValue().set(
            userKey,
            hash,
            refreshTokenExpiration,
            TimeUnit.MILLISECONDS
        );
        redisTemplate.opsForValue().set(
            tokenKey,
            userId.toString(),
            refreshTokenExpiration,
            TimeUnit.MILLISECONDS
        );

        return refreshToken;
    }

    /**
     * Resolves the user id for a raw refresh token.
     *
     * @param refreshToken raw token from the client
     * @return user id, or null when the token is unknown
     */
    public Long getUserIdFromRefreshToken(String refreshToken) {
        String userIdStr = redisTemplate.opsForValue().get(tokenKey(hashToken(refreshToken)));
        return userIdStr != null ? Long.parseLong(userIdStr) : null;
    }

    /**
     * Checks that the presented token is the one stored for that user.
     *
     * @param userId user id
     * @param refreshToken raw token from the client
     * @return true when the stored hash matches
     */
    public Boolean validateRefreshToken(Long userId, String refreshToken) {
        String storedHash = redisTemplate.opsForValue().get(userKey(userId));
        return sameHash(storedHash, hashToken(refreshToken));
    }

    /**
     * Deletes both mappings for a user. Logout uses this.
     *
     * @param userId user id
     */
    public void revokeRefreshToken(Long userId) {
        String userKey = userKey(userId);
        String storedHash = redisTemplate.opsForValue().get(userKey);
        redisTemplate.delete(userKey);
        if (storedHash != null) {
            redisTemplate.delete(tokenKey(storedHash));
        }
    }

    private String userKey(Long userId) {
        return prefixed("refresh_token:" + userId);
    }

    private String tokenKey(String hash) {
        return prefixed("token_user:" + hash);
    }

    private String prefixed(String key) {
        if (keyPrefix == null || keyPrefix.isBlank()) {
            return key;
        }
        return keyPrefix + key;
    }

    private static String hashToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private static boolean sameHash(String stored, String presented) {
        if (stored == null || presented == null) {
            return false;
        }
        return MessageDigest.isEqual(
                stored.getBytes(StandardCharsets.UTF_8),
                presented.getBytes(StandardCharsets.UTF_8)
        );
    }
}
