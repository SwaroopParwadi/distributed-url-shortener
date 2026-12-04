package com.urlshortener.redirect;

import com.urlshortener.analytics.ClickRecorder;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class RedirectController {

    public static final String ROUTE = "/{shortCode:"
            + "(?!(?i:api|admin|auth|login|logout|signin|signup|register|health|actuator|"
            + "swagger|swagger-ui|docs|assets|static|error|dashboard|settings|analytics|"
            + "links|index|home)$)[A-Za-z0-9_-]{1,32}}";

    private final RedirectService redirects;
    private final ClickRecorder clicks;

    public RedirectController(RedirectService redirects, ClickRecorder clicks) {
        this.redirects = redirects;
        this.clicks = clicks;
    }

    @GetMapping(ROUTE)
    public ResponseEntity<Void> redirect(@PathVariable("shortCode") String shortCode,
            HttpServletRequest request) {
        RedirectService.ResolvedLink link = redirects.resolveLink(shortCode);
        if ("GET".equals(request.getMethod())) {
            clicks.record(link.linkId());
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .cacheControl(CacheControl.noStore())
                .location(link.destination())
                .build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Void> redirectError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode())
                .cacheControl(CacheControl.noStore())
                .build();
    }
}
