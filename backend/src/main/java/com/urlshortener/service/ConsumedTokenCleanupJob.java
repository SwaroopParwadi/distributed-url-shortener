package com.urlshortener.service;

import com.urlshortener.repository.ConsumedTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ConsumedTokenCleanupJob {

    private static final Logger log =
            LoggerFactory.getLogger(ConsumedTokenCleanupJob.class);

    private final ConsumedTokenRepository consumedTokenRepository;

    public ConsumedTokenCleanupJob(
            ConsumedTokenRepository consumedTokenRepository) {

        this.consumedTokenRepository = consumedTokenRepository;
    }

    @Scheduled(
            initialDelayString = "${app.security.consumed-token-cleanup-initial-delay-ms:60000}",
            fixedDelayString = "${app.security.consumed-token-cleanup-interval-ms:3600000}"
    )
    @Transactional
    public void removeExpiredTokens() {

        int removed = consumedTokenRepository.deleteExpiredTokens();

        if (removed > 0) {
            log.info(
                    "Removed {} expired consumed verification tokens",
                    removed
            );
        }
    }
}
