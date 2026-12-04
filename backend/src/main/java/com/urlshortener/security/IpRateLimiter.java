package com.urlshortener.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;

@Component
public class IpRateLimiter {

    private static final Logger log =
            LoggerFactory.getLogger(IpRateLimiter.class);

    private static final DefaultRedisScript<String> INCREMENT =
            new DefaultRedisScript<>("""
                    local current = redis.call('INCR', KEYS[1])

                    if current == 1 then
                        redis.call('PEXPIRE', KEYS[1], ARGV[1])
                    end

                    local ttl = redis.call('PTTL', KEYS[1])

                    return tostring(current) .. ':' .. tostring(ttl)
                    """, String.class);

    private final StringRedisTemplate redis;

    public IpRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public Decision check(
            String scope,
            String clientAddress,
            int limit,
            Duration window) {

        if (limit < 1 || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException(
                    "Rate-limit configuration must be positive"
            );
        }

        String key =
                "url-shortener:rate-limit:v1:"
                        + scope
                        + ":"
                        + hashAddress(clientAddress);

        try {
            String result = redis.execute(
                    INCREMENT,
                    List.of(key),
                    Long.toString(window.toMillis())
            );

            if (result == null) {
                return Decision.allowWithoutRedis(limit);
            }

            String[] values = result.split(":", 2);

            if (values.length != 2) {
                return Decision.allowWithoutRedis(limit);
            }

            long count = Long.parseLong(values[0]);
            long ttlMillis = Long.parseLong(values[1]);

            int remaining =
                    (int) Math.max(0, limit - count);

            long retryAfterSeconds = Math.max(
                    1,
                    (ttlMillis + 999) / 1000
            );

            return new Decision(
                    count <= limit,
                    limit,
                    remaining,
                    retryAfterSeconds
            );

        } catch (
                DataAccessException |
                IllegalArgumentException exception) {

            log.debug(
                    "Rate limiter unavailable ({})",
                    exception.getClass().getSimpleName()
            );

            return Decision.allowWithoutRedis(limit);
        }
    }

    private String hashAddress(String clientAddress) {

        String value =
                clientAddress == null ||
                clientAddress.isBlank()
                        ? "unknown"
                        : clientAddress;

        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return HexFormat.of().formatHex(
                    digest.digest(
                            value.getBytes(
                                    StandardCharsets.UTF_8
                            )
                    )
            );

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 is unavailable",
                    exception
            );
        }
    }

    public record Decision(
            boolean allowed,
            int limit,
            int remaining,
            long retryAfterSeconds) {

        private static Decision allowWithoutRedis(
                int limit) {

            return new Decision(
                    true,
                    limit,
                    limit,
                    0
            );
        }
    }
}