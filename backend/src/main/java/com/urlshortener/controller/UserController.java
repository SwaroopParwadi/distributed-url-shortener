package com.urlshortener.controller;

import com.urlshortener.entity.User;

import com.urlshortener.service.UserService;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {

        this.userService = userService;
    }

    @GetMapping("/me")
    public UserProfile getCurrentUser(

            @AuthenticationPrincipal Jwt jwt) {

        Long userId = Long.parseLong(
                jwt.getSubject()
        );

        User user = userService.getUserById(userId);

        return new UserProfile(

                user.getId(),

                user.getEmail(),

                user.getRole(),

                user.getStatus(),

                user.getCreatedAt()
        );
    }

    public record UserProfile(

            Long id,

            String email,

            String role,

            String status,

            Instant createdAt

    ) {
    }
}