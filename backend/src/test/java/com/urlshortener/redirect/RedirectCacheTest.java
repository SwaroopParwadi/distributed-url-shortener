package com.urlshortener.redirect;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.urlshortener.entity.ShortLink;
import com.urlshortener.repository.ShortLinkRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RedirectCacheTest {

    private static final String CODE = "aB_9-Z";
    private static final String KEY = "url-shortener:redirect:v1:" + CODE;
    private static final String URL = "https://example.com/a%2Fb?q=one%26two";

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ShortLinkRepository repository = mock(ShortLinkRepository.class);
    private final RedirectCache cache = new RedirectCache(redis, 30);
    private final RedirectService redirects = new RedirectService(repository, cache);

    @Test
    void servesACachedDestinationWithoutReadingPostgres() {
        when(redis.<String>execute(any(), eq(List.of(KEY)), anyString()))
                .thenReturn("42\n\n" + URL);

        assertEquals(new RedirectService.ResolvedLink(42L, URI.create(URL)), redirects.resolveLink(CODE));
        verifyNoInteractions(repository);
    }

    @Test
    void readsPostgresAndFillsAnEmptyCache() {
        returnNewLease();
        activeLink();

        assertEquals(URI.create(URL), redirects.resolve(CODE));

        verify(redis).<Long>execute(any(), eq(List.of(KEY)), startsWith("lease:"),
                eq("30000"), eq("42\n\n" + URL));
    }

    @Test
    void readsPostgresWhenRedisIsUnavailable() {
        when(redis.<String>execute(any(), eq(List.of(KEY)), anyString()))
                .thenThrow(new RedisConnectionFailureException("Redis unavailable"));
        activeLink();

        assertEquals(URI.create(URL), redirects.resolve(CODE));
        verify(repository).findByShortCode(CODE);
    }

    @Test
    void ignoresAnExpiredCachedDestination() {
        when(redis.<String>execute(any(), eq(List.of(KEY)), anyString()))
                .thenReturn("42\n" + Instant.EPOCH + "\nhttps://old.example.com");
        activeLink();

        assertEquals(URI.create(URL), redirects.resolve(CODE));
        verify(repository).findByShortCode(CODE);
    }

    @Test
    void releasesTheLeaseForAnUnknownLinkWithoutCachingTheMiss() {
        returnNewLease();
        when(repository.findByShortCode(CODE)).thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> redirects.resolve(CODE));

        assertEquals(404, error.getStatusCode().value());
        verify(redis).<Long>execute(any(), eq(List.of(KEY)), startsWith("lease:"),
                eq("0"), eq(""));
    }

    @Test
    void waitsForCommitBeforeEvicting() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        try {
            cache.evictAfterCommit(CODE);
            verifyNoInteractions(redis);

            var callbacks = TransactionSynchronizationManager.getSynchronizations();
            assertEquals(1, callbacks.size());
            callbacks.forEach(TransactionSynchronization::afterCommit);

            verify(redis).delete(KEY);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    private void returnNewLease() {
        when(redis.<String>execute(any(), eq(List.of(KEY)), anyString()))
                .thenAnswer(call -> call.getArgument(2, String.class));
    }

    private void activeLink() {
        ShortLink link = mock(ShortLink.class);
        when(link.getId()).thenReturn(42L);
        when(link.isActive()).thenReturn(true);
        when(link.getOriginalUrl()).thenReturn(URL);
        when(repository.findByShortCode(CODE)).thenReturn(Optional.of(link));
    }
}
