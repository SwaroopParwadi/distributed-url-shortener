package com.urlshortener.service;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;

import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class UrlValidationServiceTest {

    private final UrlValidationService service =
            new UrlValidationService();

    @Test
    void shouldAcceptValidHttpsUrl() {

        String url = "https://example.com/products?id=123";

        assertEquals(
                url,
                service.validateOriginalUrl(url)
        );
    }

    @Test
    void shouldAcceptValidHttpUrl() {

        String url = "http://example.com";

        assertEquals(
                url,
                service.validateOriginalUrl(url)
        );
    }

    @Test
    void shouldRejectUrlWithoutScheme() {

        assertBadRequest(
                () -> service.validateOriginalUrl(
                        "www.example.com"
                )
        );
    }

    @Test
    void shouldRejectJavascriptUrl() {

        assertBadRequest(
                () -> service.validateOriginalUrl(
                        "javascript:alert(1)"
                )
        );
    }

    @Test
    void shouldRejectFtpUrl() {

        assertBadRequest(
                () -> service.validateOriginalUrl(
                        "ftp://example.com/file"
                )
        );
    }

    @Test
    void shouldRejectMissingHostname() {

        assertBadRequest(
                () -> service.validateOriginalUrl(
                        "https://"
                )
        );
    }

    @Test
    void shouldRejectCredentialsInUrl() {

        assertBadRequest(
                () -> service.validateOriginalUrl(
                        "https://user:password@example.com"
                )
        );
    }

    @Test
    void shouldRejectExcessivelyLongUrl() {

        String url =
                "https://example.com/" +
                "a".repeat(2050);

        assertBadRequest(
                () -> service.validateOriginalUrl(url)
        );
    }

    @Test
    void shouldRejectBackslashes() {

        assertBadRequest(
                () -> service.validateOriginalUrl(
                        "https://example.com\\test"
                )
        );
    }

    @Test
    void shouldRejectControlCharacters() {

        assertBadRequest(
                () -> service.validateOriginalUrl(
                        "https://example.com\n"
                )
        );
    }

    @Test
    void shouldRejectInvalidPort() {

        assertBadRequest(
                () -> service.validateOriginalUrl(
                        "https://example.com:99999"
                )
        );
    }

    @Test
    void shouldAcceptCustomAlias() {

        assertEquals(
                "my-project_2026",
                service.validateCustomAlias(
                        "my-project_2026"
                )
        );
    }

    @Test
    void shouldAcceptMissingAlias() {

        assertNull(
                service.validateCustomAlias(null)
        );
    }

    @Test
    void shouldRejectShortAlias() {

        assertBadRequest(
                () -> service.validateCustomAlias("abc")
        );
    }

    @Test
    void shouldRejectInvalidAliasCharacters() {

        assertBadRequest(
                () -> service.validateCustomAlias(
                        "my link!"
                )
        );
    }

    @Test
    void shouldRejectReservedAlias() {

        assertBadRequest(
                () -> service.validateCustomAlias(
                        "dashboard"
                )
        );
    }

    @Test
    void shouldRejectReservedAliasRegardlessOfCase() {

        assertBadRequest(
                () -> service.validateCustomAlias(
                        "ADMIN"
                )
        );
    }

    @Test
    void shouldAcceptFutureExpiration() {

        assertDoesNotThrow(

                () -> service.validateExpiration(

                        Instant.now()
                                .plusSeconds(3600)
                )
        );
    }

    @Test
    void shouldRejectPastExpiration() {

        assertBadRequest(

                () -> service.validateExpiration(

                        Instant.now()
                                .minusSeconds(3600)
                )
        );
    }

    @Test
    void shouldAcceptMissingExpiration() {

        assertDoesNotThrow(

                () -> service.validateExpiration(null)
        );
    }

    private void assertBadRequest(Runnable action) {

        ResponseStatusException exception =

                assertThrows(
                        ResponseStatusException.class,
                        action::run
                );

        assertEquals(

                HttpStatus.BAD_REQUEST,

                exception.getStatusCode()
        );
    }
}