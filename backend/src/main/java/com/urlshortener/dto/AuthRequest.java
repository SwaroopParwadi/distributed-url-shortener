package com.urlshortener.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AuthRequest(

        @NotBlank(
                message = "Verification token is required"
        )
        @Size(max = 4096)
        String verificationToken

) {
}