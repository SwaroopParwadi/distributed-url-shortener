package com.urlshortener.service;

import com.urlshortener.dto.CreateLinkRequest;
import com.urlshortener.dto.LinkResponse;
import com.urlshortener.entity.ShortLink;
import com.urlshortener.repository.ShortLinkRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LinkServiceTest {

    private static final String ORIGINAL_URL =
            "https://example.com/article";

    private ShortLinkRepository repository;

    private LinkService service;

    @BeforeEach
    void setUp() {

        repository = mock(ShortLinkRepository.class);

        service = new LinkService(
                repository,
                new UrlValidationService(),
                "http://localhost:8080"
        );
    }

    // ==========================================
    // TEST 1: GENERATED GUEST LINK
    // ==========================================

    @Test
    void shouldCreateGeneratedGuestLink() {

        CreateLinkRequest request =
                new CreateLinkRequest(
                        ORIGINAL_URL,
                        null,
                        null,
                        null
                );

        when(repository.nextId())
                .thenReturn(1000000L);

        when(repository.insertIfAvailable(
                eq(1000000L),
                isNull(),
                eq("4C92"),
                eq(ORIGINAL_URL),
                isNull(),
                any(Instant.class),
                isNull()
        )).thenReturn(1);

        // Create the mock before starting repository stubbing.
        ShortLink createdLink = mockLink(
                1000000L,
                "4C92",
                null
        );

        when(repository.findById(1000000L))
                .thenReturn(Optional.of(createdLink));

        LinkResponse response =
                service.createLink(request, null);

        assertEquals(
                "4C92",
                response.shortCode()
        );

        assertEquals(
                "http://localhost:8080/4C92",
                response.shortUrl()
        );

        assertNull(response.userId());
    }

    // ==========================================
    // TEST 2: AUTHENTICATED CUSTOM LINK
    // ==========================================

    @Test
    void shouldCreateAuthenticatedCustomLink() {

        CreateLinkRequest request =
                new CreateLinkRequest(
                        ORIGINAL_URL,
                        "my-project",
                        null,
                        null
                );

        when(repository.nextId())
                .thenReturn(1000001L);

        when(repository.insertIfAvailable(
                eq(1000001L),
                eq(1L),
                eq("my-project"),
                eq(ORIGINAL_URL),
                isNull(),
                any(Instant.class),
                isNull()
        )).thenReturn(1);

        // Create the mock separately.
        ShortLink createdLink = mockLink(
                1000001L,
                "my-project",
                1L
        );

        when(repository.findById(1000001L))
                .thenReturn(Optional.of(createdLink));

        LinkResponse response =
                service.createLink(request, 1L);

        assertEquals(
                "my-project",
                response.shortCode()
        );

        assertEquals(
                1L,
                response.userId()
        );
    }

    // ==========================================
    // TEST 3: DUPLICATE CUSTOM ALIAS
    // ==========================================

    @Test
    void shouldRejectDuplicateCustomAlias() {

        CreateLinkRequest request =
                new CreateLinkRequest(
                        ORIGINAL_URL,
                        "existing-alias",
                        null,
                        null
                );

        when(repository.nextId())
                .thenReturn(1000000L);

        when(repository.insertIfAvailable(
                anyLong(),
                isNull(),
                eq("existing-alias"),
                eq(ORIGINAL_URL),
                isNull(),
                any(Instant.class),
                isNull()
        )).thenReturn(0);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createLink(
                                request,
                                null
                        )
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    // ==========================================
    // TEST 4: RETRY GENERATED CODE COLLISION
    // ==========================================

    @Test
    void shouldRetryWhenGeneratedCodeAlreadyExists() {

        CreateLinkRequest request =
                new CreateLinkRequest(
                        ORIGINAL_URL,
                        null,
                        null,
                        null
                );

        when(repository.nextId())
                .thenReturn(
                        1000000L,
                        1000001L
                );

        when(repository.insertIfAvailable(
                anyLong(),
                isNull(),
                anyString(),
                eq(ORIGINAL_URL),
                isNull(),
                any(Instant.class),
                isNull()
        )).thenReturn(0, 1);

        // Create the mock separately.
        ShortLink createdLink = mockLink(
                1000001L,
                "4C93",
                null
        );

        when(repository.findById(1000001L))
                .thenReturn(Optional.of(createdLink));

        LinkResponse response =
                service.createLink(request, null);

        assertEquals(
                "4C93",
                response.shortCode()
        );

        verify(repository, times(2)).nextId();
    }

    // ==========================================
    // TEST 5: MAXIMUM RETRY LIMIT
    // ==========================================

    @Test
    void shouldStopAfterMaximumRetries() {

        CreateLinkRequest request =
                new CreateLinkRequest(
                        ORIGINAL_URL,
                        null,
                        null,
                        null
                );

        when(repository.nextId())
                .thenReturn(
                        1000000L,
                        1000001L,
                        1000002L,
                        1000003L,
                        1000004L,
                        1000005L,
                        1000006L,
                        1000007L,
                        1000008L,
                        1000009L
                );

        when(repository.insertIfAvailable(
                anyLong(),
                isNull(),
                anyString(),
                eq(ORIGINAL_URL),
                isNull(),
                any(Instant.class),
                isNull()
        )).thenReturn(0);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createLink(
                                request,
                                null
                        )
                );

        assertEquals(
                HttpStatus.SERVICE_UNAVAILABLE,
                exception.getStatusCode()
        );

        verify(repository, times(10)).nextId();
    }

    // ==========================================
    // TEST 6: INVALID URL VALIDATION
    // ==========================================

    @Test
    void shouldRejectInvalidUrlBeforeDatabaseAccess() {

        CreateLinkRequest request =
                new CreateLinkRequest(
                        "javascript:alert(1)",
                        null,
                        null,
                        null
                );

        assertThrows(
                ResponseStatusException.class,
                () -> service.createLink(
                        request,
                        null
                )
        );

        verifyNoInteractions(repository);
    }

    // ==========================================
    // HELPER METHOD: CREATE MOCK SHORT LINK
    // ==========================================

    private ShortLink mockLink(
            Long id,
            String code,
            Long userId) {

        ShortLink link = mock(ShortLink.class);

        when(link.getId())
                .thenReturn(id);

        when(link.getShortCode())
                .thenReturn(code);

        when(link.getOriginalUrl())
                .thenReturn(ORIGINAL_URL);

        when(link.getUserId())
                .thenReturn(userId);

        when(link.isActive())
                .thenReturn(true);

        when(link.getCreatedAt())
                .thenReturn(Instant.now());

        return link;
    }
}