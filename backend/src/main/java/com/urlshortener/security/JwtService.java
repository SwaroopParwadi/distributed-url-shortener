package com.urlshortener.security;

import com.urlshortener.entity.User;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private final byte[] secret;
    private final String issuer;
    private final String audience;
    private final long expirationSeconds;

    public JwtService(
            @Value("${app.jwt.secret}")
            String secret,

            @Value("${app.jwt.issuer}")
            String issuer,

            @Value("${app.jwt.audience}")
            String audience,

            @Value("${app.jwt.expiration-seconds}")
            long expirationSeconds) {

        this.secret =
                secret.getBytes(StandardCharsets.UTF_8);

        this.issuer = issuer;
        this.audience = audience;
        this.expirationSeconds = expirationSeconds;

        if (this.secret.length < 32) {
            throw new IllegalStateException(
                    "Application JWT secret is too short"
            );
        }

        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException(
                    "Application JWT issuer is required"
            );
        }

        if (audience == null || audience.isBlank()) {
            throw new IllegalStateException(
                    "Application JWT audience is required"
            );
        }

        if (expirationSeconds <= 0 ||
                expirationSeconds > 3600) {

            throw new IllegalStateException(
                    "Application JWT expiry must be " +
                    "between 1 and 3600 seconds"
            );
        }
    }

    public String generateToken(User user) {

        Instant now = Instant.now();

        JWTClaimsSet claims =
                new JWTClaimsSet.Builder()

                        .issuer(issuer)

                        .audience(audience)

                        .subject(
                                user.getId().toString()
                        )

                        .claim(
                                "email",
                                user.getEmail()
                        )

                        .claim(
                                "role",
                                user.getRole()
                        )

                        .claim(
                                "token_type",
                                "access"
                        )

                        .issueTime(Date.from(now))

                        .expirationTime(
                                Date.from(
                                        now.plusSeconds(
                                                expirationSeconds
                                        )
                                )
                        )

                        .jwtID(
                                UUID.randomUUID().toString()
                        )

                        .build();

        JWSHeader header =
                new JWSHeader.Builder(
                        JWSAlgorithm.HS256
                )
                        .type(JOSEObjectType.JWT)
                        .build();

        SignedJWT signedJWT =
                new SignedJWT(header, claims);

        try {
            signedJWT.sign(
                    new MACSigner(secret)
            );

            return signedJWT.serialize();

        } catch (JOSEException exception) {
            throw new IllegalStateException(
                    "Could not generate access token",
                    exception
            );
        }
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }
}