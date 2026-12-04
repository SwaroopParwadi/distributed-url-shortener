package com.urlshortener.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record OtpVerifyRequest(

        @NotBlank(message = "Email is required")
        @Email(message = "Enter a valid email address")
        @Size(max = 255)
        String email,

        @NotBlank(message = "Purpose is required")
        @Pattern(
                regexp = "signup|signin",
                message = "Purpose must be signup or signin"
        )
        String purpose,

        @NotBlank(message = "OTP is required")
        @Pattern(
                regexp = "[0-9]{6}",
                message = "OTP must contain exactly 6 digits"
        )
        String code

) {
}