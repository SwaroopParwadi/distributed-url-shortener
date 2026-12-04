package com.urlshortener.controller;

import java.util.List;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.urlshortener.dto.LinkResponse;
import com.urlshortener.dto.UpdateLinkRequest;
import com.urlshortener.service.LinkManagementService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/links")
public class LinkManagementController {

    private final LinkManagementService management;

    public LinkManagementController(LinkManagementService management) {
        this.management = management;
    }

    @GetMapping
    public LinkPage list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        Long ownerId = ownerId(jwt);
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size");
        }
        Page<LinkResponse> results = management.list(ownerId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        return new LinkPage(results.getContent(), results.getNumber(), results.getSize(),
                results.getTotalElements(), results.getTotalPages());
    }

    @GetMapping("/{id}")
    public LinkResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable("id") Long id) {
        return management.get(ownerId(jwt), id);
    }

    @PatchMapping("/{id}")
    public LinkResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable("id") Long id,
            @RequestBody ObjectNode body) {
        return management.update(ownerId(jwt), id, UpdateLinkRequest.fromJson(body));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable("id") Long id) {
        management.delete(ownerId(jwt), id);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ManagementError> managementError(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(new ManagementError(ex.getReason()));
    }

    private static Long ownerId(Jwt jwt) {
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

    public record LinkPage(List<LinkResponse> content, int page, int size,
            long totalElements, int totalPages) {
    }

    public record ManagementError(String message) {
    }
}
