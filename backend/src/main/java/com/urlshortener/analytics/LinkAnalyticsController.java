package com.urlshortener.analytics;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class LinkAnalyticsController {

    private final LinkAnalyticsService service;

    public LinkAnalyticsController(LinkAnalyticsService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/links/{id}/analytics")
    public LinkAnalyticsService.Analytics get(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("id") long id, @RequestParam(name = "days", defaultValue = "30") int days) {
        long ownerId = ownerId(jwt);
        if (days < 1 || days > 90) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be from 1 to 90");
        }
        return service.analytics(ownerId, id, days);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<AnalyticsError> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(new AnalyticsError(ex.getReason()));
    }

    private static long ownerId(Jwt jwt) {
        if (jwt != null) {
            try {
                long id = Long.parseLong(jwt.getSubject());
                if (id > 0) {
                    return id;
                }
            } catch (NumberFormatException ex) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid account");
            }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Valid account required");
    }

    public record AnalyticsError(String message) {
    }
}
