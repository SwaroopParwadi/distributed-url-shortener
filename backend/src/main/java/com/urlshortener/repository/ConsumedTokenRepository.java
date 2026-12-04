package com.urlshortener.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;

@Repository
public class ConsumedTokenRepository {

    private final JdbcTemplate jdbcTemplate;

    public ConsumedTokenRepository(
            JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean consume(
            String tokenHash,
            Instant expiresAt) {

        String sql = """
                INSERT INTO consumed_verification_tokens
                (
                    token_hash,
                    consumed_at,
                    expires_at
                )
                VALUES (?, NOW(), ?)
                ON CONFLICT (token_hash) DO NOTHING
                """;

        int inserted = jdbcTemplate.update(
                sql,
                tokenHash,
                Timestamp.from(expiresAt)
        );

        return inserted == 1;
    }

    public int deleteExpiredTokens() {

        return jdbcTemplate.update("""
                DELETE FROM consumed_verification_tokens
                WHERE expires_at < NOW()
                """);
    }
}