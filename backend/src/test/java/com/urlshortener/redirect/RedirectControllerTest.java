package com.urlshortener.redirect;

import java.time.Instant;
import java.util.Optional;

import com.urlshortener.analytics.ClickRecorder;
import com.urlshortener.entity.ShortLink;
import com.urlshortener.repository.ShortLinkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RedirectControllerTest {

    private static final String CODE = "aB_9-Z";
    private static final String DESTINATION = "https://example.com/a%2Fb?q=x%26y#details";

    private ShortLinkRepository repository;
    private MockMvc mvc;
    private ClickRecorder clicks;

    @BeforeEach
    void setUp() {
        repository = mock(ShortLinkRepository.class);
        clicks = mock(ClickRecorder.class);
        mvc = MockMvcBuilders.standaloneSetup(
                new RedirectController(new RedirectService(repository,
                        new RedirectCache(mock(StringRedisTemplate.class), 0)), clicks)).build();
    }

    @Test
    void redirectsToTheStoredUrlWithItsQueryAndFragment() throws Exception {
        storedLink(true, null, DESTINATION);
        mvc.perform(get("/" + CODE).queryParam("ignored", "value"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", DESTINATION))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(clicks).record(42L);
    }

    @Test
    void resolvesHeadForAnUnexpiredLink() throws Exception {
        storedLink(true, Instant.MAX, DESTINATION);
        mvc.perform(head("/" + CODE))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", DESTINATION));
        verifyNoInteractions(clicks);
    }

    @Test
    void returnsNotFoundForAnUnknownCode() throws Exception {
        when(repository.findByShortCode(CODE)).thenReturn(Optional.empty());
        mvc.perform(get("/" + CODE))
                .andExpect(status().isNotFound())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void returnsGoneForAnExpiredLink() throws Exception {
        storedLink(true, Instant.EPOCH, DESTINATION);
        mvc.perform(get("/" + CODE))
                .andExpect(status().isGone())
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void returnsGoneForADisabledLink() throws Exception {
        storedLink(false, null, DESTINATION);
        mvc.perform(get("/" + CODE))
                .andExpect(status().isGone())
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void excludesReservedAndMalformedPathsFromLookup() throws Exception {
        mvc.perform(get("/LOGIN")).andExpect(status().isNotFound());
        mvc.perform(get("/a.b")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/links")).andExpect(status().isNotFound());
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsAnInvalidStoredDestination() throws Exception {
        storedLink(true, null, "//example.com/page");
        mvc.perform(get("/" + CODE))
                .andExpect(status().isInternalServerError())
                .andExpect(header().doesNotExist("Location"));
    }

    private void storedLink(boolean active, Instant expiresAt, String originalUrl) {
        ShortLink link = mock(ShortLink.class);
        when(link.getId()).thenReturn(42L);
        when(link.isActive()).thenReturn(active);
        when(link.getExpiresAt()).thenReturn(expiresAt);
        when(link.getOriginalUrl()).thenReturn(originalUrl);
        when(repository.findByShortCode(CODE)).thenReturn(Optional.of(link));
    }
}
