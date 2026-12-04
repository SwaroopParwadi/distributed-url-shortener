package com.urlshortener.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.URISyntaxException;

import java.time.Instant;

import java.util.Locale;
import java.util.Set;

@Service
public class UrlValidationService {

    private static final int MAX_URL_LENGTH = 2048;

    private static final Instant MAX_EXPIRATION =
        Instant.parse("9999-12-31T23:59:59Z");

    private static final Set<String> ALLOWED_SCHEMES =
            Set.of("http", "https");

    private static final Set<String> RESERVED_CODES =
            Set.of(
                    "api",
                    "admin",
                    "auth",
                    "login",
                    "logout",
                    "signin",
                    "signup",
                    "register",
                    "health",
                    "actuator",
                    "swagger",
                    "swagger-ui",
                    "docs",
                    "assets",
                    "static",
                    "error",
                    "favicon.ico",
                    "robots.txt",
                    "dashboard",
                    "settings",
                    "analytics",
                    "links",
                    "index",
                    "home"
            );

    public String validateOriginalUrl(String originalUrl) {

        if (originalUrl == null || originalUrl.isBlank()) {

            throw badRequest(
                    "Original URL is required"
            );
        }

        // Reject raw control characters, even at URL boundaries.
        if (originalUrl.chars().anyMatch(
                Character::isISOControl
        )) {

            throw badRequest(
                    "URL contains invalid control characters"
            );
        }

        String cleanedUrl = originalUrl.trim();

        if (cleanedUrl.length() > MAX_URL_LENGTH) {

            throw badRequest(
                    "URL cannot exceed 2048 characters"
            );
        }

        // Prevent ambiguous browser URL interpretation.
        if (cleanedUrl.contains("\\")) {

            throw badRequest(
                    "URL cannot contain backslashes"
            );
        }

        try {

            URI uri = new URI(cleanedUrl);

            String scheme = uri.getScheme();

            if (scheme == null ||
                    !ALLOWED_SCHEMES.contains(
                            scheme.toLowerCase(Locale.ROOT)
                    )) {

                throw badRequest(
                        "Only HTTP and HTTPS URLs are allowed"
                );
            }

            if (uri.isOpaque() ||
                    uri.getHost() == null ||
                    uri.getHost().isBlank()) {

                throw badRequest(
                        "URL must contain a valid hostname"
                );
            }

            // Prevent misleading URLs containing credentials.
            if (uri.getRawUserInfo() != null) {

                throw badRequest(
                        "URLs containing usernames or passwords are not allowed"
                );
            }

            int port = uri.getPort();

            if (port == 0 || port > 65535) {

                throw badRequest(
                        "URL contains an invalid port"
                );
            }

            String validatedUrl = uri.toASCIIString();

            if (validatedUrl.length() > MAX_URL_LENGTH) {

                throw badRequest(
                        "Encoded URL exceeds the maximum allowed length"
                );
            }

            return validatedUrl;

        } catch (URISyntaxException exception) {

            throw badRequest(
                    "Invalid URL format"
            );
        }
    }

    public String validateCustomAlias(String customAlias) {

        if (customAlias == null) {
            return null;
        }

        if (!customAlias.matches(
                "[A-Za-z0-9_-]{4,32}"
        )) {

            throw badRequest(
                    "Custom alias must contain 4 to 32 letters, " +
                    "numbers, hyphens or underscores"
            );
        }

        if (isReservedCode(customAlias)) {

            throw badRequest(
                    "This custom alias is reserved"
            );
        }

        return customAlias;
    }

    public boolean isReservedCode(String code) {

        if (code == null) {
            return false;
        }

        return RESERVED_CODES.contains(
                code.toLowerCase(Locale.ROOT)
        );
    }

    public void validateExpiration(Instant expiresAt) {

        if (expiresAt == null) {
            return;
        }

        if (!expiresAt.isAfter(Instant.now())) {
            throw badRequest(
                    "Expiration time must be in the future"
            );
        }

        if (expiresAt.isAfter(MAX_EXPIRATION)) {
            throw badRequest(
                    "Expiration time cannot be later than year 9999"
            );
        }
    }

    public String normalizeTitle(String title) {

        if (title == null || title.isBlank()) {
            return null;
        }

        if (title.chars().anyMatch(
                Character::isISOControl
        )) {

            throw badRequest(
                    "Title contains invalid control characters"
            );
        }

        String cleanedTitle = title.trim();

        if (cleanedTitle.length() > 255) {

            throw badRequest(
                    "Title cannot exceed 255 characters"
            );
        }

        return cleanedTitle;
    }

    private ResponseStatusException badRequest(
            String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }
}