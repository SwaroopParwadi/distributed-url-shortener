package com.urlshortener.service;

import com.urlshortener.dto.CreateLinkRequest;
import com.urlshortener.dto.LinkResponse;

import com.urlshortener.entity.ShortLink;

import com.urlshortener.repository.ShortLinkRepository;

import com.urlshortener.util.Base62Encoder;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.http.HttpStatus;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;

@Service
public class LinkService {

    private static final int MAX_CODE_GENERATION_ATTEMPTS = 10;

    private final ShortLinkRepository shortLinkRepository;

    private final UrlValidationService urlValidationService;

    private final String baseUrl;

    public LinkService(

            ShortLinkRepository shortLinkRepository,

            UrlValidationService urlValidationService,

            @Value("${app.base-url}")
            String baseUrl) {

        this.shortLinkRepository = shortLinkRepository;

        this.urlValidationService = urlValidationService;

        this.baseUrl = validateBaseUrl(baseUrl);
    }

    // ==========================================
    // MAIN CREATE LINK METHOD
    // ==========================================

    @Transactional
    public LinkResponse createLink(

            CreateLinkRequest request,

            Long userId) {

        String originalUrl =
                urlValidationService.validateOriginalUrl(
                        request.originalUrl()
                );

        String customAlias =
                urlValidationService.validateCustomAlias(
                        request.customAlias()
                );

        String title =
                urlValidationService.normalizeTitle(
                        request.title()
                );

        urlValidationService.validateExpiration(
                request.expiresAt()
        );

        if (customAlias != null) {

            return createCustomLink(

                    originalUrl,

                    customAlias,

                    title,

                    request.expiresAt(),

                    userId
            );
        }

        return createGeneratedLink(

                originalUrl,

                title,

                request.expiresAt(),

                userId
        );
    }

    // ==========================================
    // CREATE LINK USING CUSTOM ALIAS
    // ==========================================

    private LinkResponse createCustomLink(

            String originalUrl,

            String customAlias,

            String title,

            Instant expiresAt,

            Long userId) {

        Long id = shortLinkRepository.nextId();

        Instant now = Instant.now();

        urlValidationService.validateExpiration(expiresAt);

        int inserted = shortLinkRepository.insertIfAvailable(

                id,

                userId,

                customAlias,

                originalUrl,

                title,

                now,

                expiresAt
        );

        if (inserted == 0) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "The requested custom alias is already in use"
            );
        }

        return getCreatedLink(id);
    }

    // ==========================================
    // CREATE LINK USING BASE62
    // ==========================================

    private LinkResponse createGeneratedLink(

            String originalUrl,

            String title,

            Instant expiresAt,

            Long userId) {

        for (
                int attempt = 0;
                attempt < MAX_CODE_GENERATION_ATTEMPTS;
                attempt++
        ) {

            Long id = shortLinkRepository.nextId();

            String shortCode = Base62Encoder.encode(id);

            if (urlValidationService.isReservedCode(shortCode)) {

                continue;
            }

            Instant now = Instant.now();

            urlValidationService.validateExpiration(expiresAt);

            int inserted =
                    shortLinkRepository.insertIfAvailable(

                            id,

                            userId,

                            shortCode,

                            originalUrl,

                            title,

                            now,

                            expiresAt
                    );

            if (inserted == 1) {

                return getCreatedLink(id);
            }

            // A custom alias may have occupied this Base62 code.
            // Allocate a new ID and retry.
        }

        throw new ResponseStatusException(

                HttpStatus.SERVICE_UNAVAILABLE,

                "Could not allocate a short code. Please try again."
        );
    }

    // ==========================================
    // RETRIEVE NEWLY CREATED LINK
    // ==========================================

    private LinkResponse getCreatedLink(Long id) {

        ShortLink link = shortLinkRepository

                .findById(id)

                .orElseThrow(() ->

                        new IllegalStateException(
                                "Created link could not be retrieved"
                        )
                );

        return toResponse(link);
    }

    // ==========================================
    // ENTITY TO RESPONSE MAPPING
    // ==========================================

    public LinkResponse toResponse(ShortLink link) {

        return new LinkResponse(

                link.getId(),

                link.getShortCode(),

                buildShortUrl(
                        link.getShortCode()
                ),

                link.getOriginalUrl(),

                link.getTitle(),

                link.isActive(),

                link.getCreatedAt(),

                link.getExpiresAt(),

                link.getUserId()
        );
    }

    // ==========================================
    // BUILD PUBLIC SHORT URL
    // ==========================================

    private String buildShortUrl(String shortCode) {

        return baseUrl + "/" + shortCode;
    }

    private String validateBaseUrl(String value) {

        try {

            URI uri = URI.create(value);

            String scheme = uri.getScheme();

            if (scheme == null ||
                    (!scheme.equalsIgnoreCase("http") &&
                     !scheme.equalsIgnoreCase("https")) ||
                    uri.getHost() == null ||
                    uri.getRawUserInfo() != null ||
                    uri.getRawQuery() != null ||
                    uri.getRawFragment() != null ||
                    uri.getPort() == 0 ||
                    uri.getPort() > 65535) {

                throw new IllegalArgumentException();
            }

            String path = uri.getRawPath();

            if (path != null &&
                    !path.isEmpty() &&
                    !"/".equals(path)) {

                throw new IllegalArgumentException();
            }

            return value.replaceAll("/+$", "");

        } catch (RuntimeException exception) {

            throw new IllegalStateException(
                    "APP_BASE_URL must be a valid HTTP or HTTPS origin"
            );
        }
    }
}