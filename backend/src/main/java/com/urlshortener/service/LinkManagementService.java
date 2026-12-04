package com.urlshortener.service;

import com.urlshortener.dto.LinkResponse;
import com.urlshortener.dto.UpdateLinkRequest;
import com.urlshortener.entity.ShortLink;
import com.urlshortener.redirect.RedirectCache;
import com.urlshortener.repository.ShortLinkRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class LinkManagementService {

    private final ShortLinkRepository repository;
    private final EntityManager entityManager;
    private final LinkService linkService;
    private final RedirectCache cache;
    private final UrlValidationService urlValidationService;

    public LinkManagementService(
            ShortLinkRepository repository,
            EntityManager entityManager,
            LinkService linkService,
            RedirectCache cache,
            UrlValidationService urlValidationService) {

        this.repository = repository;
        this.entityManager = entityManager;
        this.linkService = linkService;
        this.cache = cache;
        this.urlValidationService = urlValidationService;
    }

    public Page<LinkResponse> list(
            Long ownerId,
            Pageable pageable) {

        return repository
                .findByUserId(ownerId, pageable)
                .map(linkService::toResponse);
    }

    public LinkResponse get(
            Long ownerId,
            Long id) {

        return repository
                .findByIdAndUserId(id, ownerId)
                .map(linkService::toResponse)
                .orElseThrow(LinkManagementService::notFound);
    }

    @Transactional
    public LinkResponse update(
            Long ownerId,
            Long id,
            UpdateLinkRequest request) {

        ShortLink link = lockOwnedLink(ownerId, id);

        if (request.titlePresent()) {
            String normalizedTitle =
                    urlValidationService.normalizeTitle(
                            request.title()
                    );

            link.setTitle(normalizedTitle);
        }

        if (request.expiryPresent()) {
            urlValidationService.validateExpiration(
                    request.expiresAt()
            );

            link.setExpiresAt(request.expiresAt());
        }

        if (request.active() != null) {
            link.setActive(request.active());
        }

        cache.evictAfterCommit(link.getShortCode());

        return linkService.toResponse(link);
    }

    @Transactional
    public void delete(
            Long ownerId,
            Long id) {

        ShortLink link = lockOwnedLink(ownerId, id);

        String shortCode = link.getShortCode();

        entityManager.remove(link);

        cache.evictAfterCommit(shortCode);
    }

    private ShortLink lockOwnedLink(
            Long ownerId,
            Long id) {

        // Serialize writes to the same link so simultaneous
        // partial updates cannot overwrite one another.
        return entityManager.createQuery("""
                select link from ShortLink link
                where link.id = :id
                and link.userId = :ownerId
                """, ShortLink.class)

                .setParameter("id", id)
                .setParameter("ownerId", ownerId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList()
                .stream()
                .findFirst()
                .orElseThrow(LinkManagementService::notFound);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Link not found"
        );
    }
}