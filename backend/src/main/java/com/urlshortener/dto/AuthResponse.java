package com.urlshortener.dto;

public record AuthResponse(

        String message,

        String accessToken,

        String tokenType,

        long expiresInSeconds,

        Long userId,

        String email,

        String role

) {
}