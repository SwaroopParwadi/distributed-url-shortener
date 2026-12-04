package com.urlshortener.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record CreateLinkRequest(

        @NotBlank(
                message = "Original URL is required"
        )
        @Size(
                max = 2048,
                message = "URL cannot exceed 2048 characters"
        )
        String originalUrl,

        @Size(
                max = 32,
                message = "Custom alias cannot exceed 32 characters"
        )
        String customAlias,

        @Future(
                message = "Expiration time must be in the future"
        )
        Instant expiresAt,

        @Size(
                max = 255,
                message = "Title cannot exceed 255 characters"
        )
        String title

) {
}