package com.urlshortener.redirect;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import com.urlshortener.redirect.RedirectService.ResolvedLink;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class RedirectCache {

    private static final Logger log = LoggerFactory.getLogger(RedirectCache.class);

    private static final DefaultRedisScript<String> LOOKUP = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if value then
                return value
            end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', 5000)
            return ARGV[1]
            """, String.class);

    // Only the reader that acquired the lease may populate or release the key.
    private static final DefaultRedisScript<Long> COMPLETE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then
                return 0
            end
            if ARGV[2] == '0' then
                return redis.call('DEL', KEYS[1])
            end
            redis.call('SET', KEYS[1], ARGV[3], 'PX', ARGV[2])
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final Duration maxTtl;

    public RedirectCache(StringRedisTemplate redis,
            @Value("${url-shortener.redirect-cache.ttl-seconds:30}") long ttlSeconds) {
        this.redis = redis;
        this.maxTtl = Duration.ofSeconds(ttlSeconds);
    }

    Lookup lookup(String shortCode) {
        if (maxTtl.isZero() || maxTtl.isNegative()) {
            return Lookup.MISS;
        }

        String lease = "lease:" + UUID.randomUUID();
        try {
            String value = redis.execute(LOOKUP, List.of(key(shortCode)), lease);
            if (lease.equals(value)) {
                return new Lookup(null, lease);
            }
            if (value == null || value.startsWith("lease:")) {
                return Lookup.MISS;
            }

            String[] fields = value.split("\n", 3);
            if (fields.length != 3) {
                return Lookup.MISS;
            }

            long linkId = Long.parseLong(fields[0]);
            String expiry = fields[1];
            if (!expiry.isEmpty() && !Instant.parse(expiry).isAfter(Instant.now())) {
                return Lookup.MISS;
            }
            URI destination = URI.create(fields[2]);
            if (linkId > 0 && RedirectService.isHttpDestination(destination)) {
                return new Lookup(new ResolvedLink(linkId, destination), null);
            }
        } catch (DataAccessException | DateTimeParseException | IllegalArgumentException ex) {
            log.debug("Redirect cache lookup failed ({})", ex.getClass().getSimpleName());
        }
        return Lookup.MISS;
    }

    void complete(String shortCode, String lease, ResolvedLink link, Instant expiresAt) {
        if (lease == null) {
            return;
        }

        long ttlMillis = 0;
        String value = "";
        if (link != null) {
            Duration remaining = expiresAt == null
                    ? maxTtl : Duration.between(Instant.now(), expiresAt);
            Duration ttl = remaining.compareTo(maxTtl) < 0 ? remaining : maxTtl;
            ttlMillis = ttl.isNegative() ? 0 : ttl.toMillis();
            value = link.linkId() + "\n" + (expiresAt == null ? "" : expiresAt.toString())
                    + "\n" + link.destination().toASCIIString();
        }

        try {
            redis.execute(COMPLETE, List.of(key(shortCode)), lease, Long.toString(ttlMillis), value);
        } catch (DataAccessException ex) {
            log.debug("Redirect cache fill failed ({})", ex.getClass().getSimpleName());
        }
    }

    public void evictAfterCommit(String shortCode) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            evict(shortCode);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                evict(shortCode);
            }
        });
    }

    private void evict(String shortCode) {
        try {
            redis.delete(key(shortCode));
        } catch (DataAccessException ex) {
            log.warn("Redirect cache invalidation failed ({})", ex.getClass().getSimpleName());
        }
    }

    private static String key(String shortCode) {
        return "url-shortener:redirect:v1:" + shortCode;
    }

    record Lookup(ResolvedLink link, String lease) {
        static final Lookup MISS = new Lookup(null, null);
    }
}
