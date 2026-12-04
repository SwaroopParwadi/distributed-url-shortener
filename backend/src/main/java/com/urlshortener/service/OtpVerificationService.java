package com.urlshortener.service;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.http.HttpStatus;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class OtpVerificationService {

    private final JwtDecoder otpDecoder;

    public OtpVerificationService(

            @Value("${app.otp.jwt-secret}")
            String secret,

            @Value("${app.otp.issuer}")
            String issuer) {

        byte[] secretBytes = secret.getBytes(
                StandardCharsets.UTF_8
        );

        if (secretBytes.length < 32) {

            throw new IllegalStateException(
                    "OTP JWT secret must be at least 32 bytes"
            );
        }

        SecretKeySpec key = new SecretKeySpec(
                secretBytes,
                "HmacSHA256"
        );

        NimbusJwtDecoder decoder = NimbusJwtDecoder

                .withSecretKey(key)

                .macAlgorithm(MacAlgorithm.HS256)

                .build();

        decoder.setJwtValidator(
                JwtValidators.createDefaultWithIssuer(issuer)
        );

        this.otpDecoder = decoder;
    }

    public VerifiedEmail verifyToken(

            String token,

            String expectedPurpose) {

        try {

            Jwt jwt = otpDecoder.decode(token);

            String email = jwt.getClaimAsString("email");

            String purpose = jwt.getClaimAsString("purpose");

            String scope = jwt.getClaimAsString("scope");

            Instant expiresAt = jwt.getExpiresAt();

            if (!"email_verified".equals(scope)) {

                throw invalidToken();
            }

            if (!expectedPurpose.equals(purpose)) {

                throw invalidToken();
            }

            if (expiresAt == null ||
                    !expiresAt.isAfter(Instant.now())) {

                throw invalidToken();
            }

            if (email == null || email.length() > 255 ||
                    !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {

                throw invalidToken();
            }

            email = email.trim()
                    .toLowerCase(Locale.ROOT);

            String tokenId = jwt.getId();

                if (tokenId == null ||
                    !tokenId.matches(
                            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
                    )) {

                throw invalidToken();
            }

                String tokenHash = sha256(
                        "universal-email-otp:" +
                                tokenId.toLowerCase(Locale.ROOT)
            );

            return new VerifiedEmail(
                    email,
                    purpose,
                    tokenHash,
                    expiresAt
            );

        } catch (JwtException exception) {

            throw invalidToken();
        }
    }

    private String sha256(String value) {

        try {

            MessageDigest digest = MessageDigest
                    .getInstance("SHA-256");

            byte[] hash = digest.digest(
                    value.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (Exception exception) {

            throw new IllegalStateException(
                    "Could not hash verification token",
                    exception
            );
        }
    }

    private ResponseStatusException invalidToken() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid or expired email verification token"
        );
    }

    public record VerifiedEmail(

            String email,

            String purpose,

            String tokenHash,

            Instant expiresAt

    ) {
    }
}