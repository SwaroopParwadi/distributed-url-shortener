package com.urlshortener.controller;

import com.urlshortener.dto.CreateLinkRequest;
import com.urlshortener.dto.LinkResponse;

import com.urlshortener.service.LinkService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/links")
public class LinkController {

    private final LinkService linkService;

    public LinkController(LinkService linkService) {

        this.linkService = linkService;
    }

    // ==========================================
    // CREATE SHORT LINK
    // ==========================================

    @PostMapping
    public ResponseEntity<LinkResponse> createLink(

            @Valid
            @RequestBody
            CreateLinkRequest request,

            @AuthenticationPrincipal
            Jwt jwt) {

        Long userId = null;

        // Guest users will have no JWT.
        if (jwt != null) {

            userId = Long.parseLong(
                    jwt.getSubject()
            );
        }

        LinkResponse response = linkService.createLink(

                request,

                userId
        );

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .header("Cache-Control", "no-store")

                .body(response);
    }
}