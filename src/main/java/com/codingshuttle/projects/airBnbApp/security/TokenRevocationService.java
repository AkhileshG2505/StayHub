package com.codingshuttle.projects.airBnbApp.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Date;

/**
 * Remembers logged-out refresh tokens (by their jti) in Redis until they would have expired
 * anyway, so the list cleans itself up.
 */
@Service
@RequiredArgsConstructor
public class TokenRevocationService {

    private static final String PREFIX = "revoked-refresh:";

    private final StringRedisTemplate redisTemplate;

    public void revoke(String jti, Date expiresAt) {
        long millisLeft = expiresAt.getTime() - System.currentTimeMillis();
        if (millisLeft <= 0) {
            return; // already expired, nothing to remember
        }
        redisTemplate.opsForValue().set(PREFIX + jti, "1", Duration.ofMillis(millisLeft));
    }

    public boolean isRevoked(String jti) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(PREFIX + jti));
    }
}
