package com.urlshortener.dto;

import java.time.Instant;

public record LinkResponse(

        Long id,

        String shortCode,

        String shortUrl,

        String originalUrl,

        String title,

        boolean active,

        Instant createdAt,

        Instant expiresAt,

        Long userId

) {
}