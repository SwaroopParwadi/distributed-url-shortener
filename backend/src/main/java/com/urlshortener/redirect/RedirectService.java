package com.urlshortener.redirect;

import java.net.URI;
import java.time.Instant;

import com.urlshortener.entity.ShortLink;
import com.urlshortener.repository.ShortLinkRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RedirectService {

    private final ShortLinkRepository shortLinks;
    private final RedirectCache cache;

    public RedirectService(ShortLinkRepository shortLinks, RedirectCache cache) {
        this.shortLinks = shortLinks;
        this.cache = cache;
    }

    public URI resolve(String shortCode) {
        return resolveLink(shortCode).destination();
    }

    public ResolvedLink resolveLink(String shortCode) {
        RedirectCache.Lookup lookup = cache.lookup(shortCode);
        if (lookup.link() != null) {
            return lookup.link();
        }

        ResolvedLink resolved = null;
        Instant expiresAt = null;
        try {
            ShortLink link = shortLinks.findByShortCode(shortCode)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

            expiresAt = link.getExpiresAt();
            if (!link.isActive() || (expiresAt != null && !expiresAt.isAfter(Instant.now()))) {
                throw new ResponseStatusException(HttpStatus.GONE);
            }

            resolved = new ResolvedLink(link.getId(), parseDestination(link.getOriginalUrl()));
            return resolved;
        } finally {
            cache.complete(shortCode, lookup.lease(), resolved, expiresAt);
        }
    }

    public record ResolvedLink(long linkId, URI destination) {
    }

    private URI parseDestination(String originalUrl) {
        URI destination;
        try {
            destination = URI.create(originalUrl);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }

        if (!isHttpDestination(destination)) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }

        return URI.create(destination.toASCIIString());
    }

    static boolean isHttpDestination(URI destination) {
        String scheme = destination.getScheme();
        return destination.getHost() != null
                && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
    }
}
