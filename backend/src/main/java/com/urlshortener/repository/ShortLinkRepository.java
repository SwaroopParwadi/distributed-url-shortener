package com.urlshortener.repository;

import com.urlshortener.entity.ShortLink;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface ShortLinkRepository
        extends JpaRepository<ShortLink, Long> {

    // Allocate a unique numeric ID using PostgreSQL.
    @Query(
            value = "SELECT nextval('short_links_id_seq')",
            nativeQuery = true
    )
    Long nextId();

    // Insert without aborting the current transaction
    // when the short code already exists.
    @Modifying
    @Query(
            value = """
                    INSERT INTO short_links (
                        id,
                        user_id,
                        short_code,
                        original_url,
                        title,
                        is_active,
                        created_at,
                        updated_at,
                        expires_at
                    )
                    VALUES (
                        :id,
                        :userId,
                        :shortCode,
                        :originalUrl,
                        :title,
                        TRUE,
                        :createdAt,
                        :createdAt,
                        :expiresAt
                    )
                    ON CONFLICT (short_code) DO NOTHING
                    """,
            nativeQuery = true
    )
    int insertIfAvailable(

            @Param("id")
            Long id,

            @Param("userId")
            Long userId,

            @Param("shortCode")
            String shortCode,

            @Param("originalUrl")
            String originalUrl,

            @Param("title")
            String title,

            @Param("createdAt")
            Instant createdAt,

            @Param("expiresAt")
            Instant expiresAt
    );

    // Required for Phase 4: redirect resolution.
    Optional<ShortLink> findByShortCode(
            String shortCode
    );

    boolean existsByShortCode(
            String shortCode
    );

    // Required for Phase 6: owner link management.
    Optional<ShortLink> findByIdAndUserId(
            Long id,
            Long userId
    );

    Page<ShortLink> findByUserId(
            Long userId,
            Pageable pageable
    );
}