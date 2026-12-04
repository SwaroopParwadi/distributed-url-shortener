package com.urlshortener.security;

import com.urlshortener.config.SecurityConfig;
import com.urlshortener.entity.User;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtServiceTest {

    private static final String APP_SECRET =
            "0123456789abcdef0123456789abcdef";

    private static final String OTP_SECRET =
            "abcdef0123456789abcdef0123456789";

    private static final String ISSUER =
            "distributed-url-shortener";

    private static final String AUDIENCE =
            "url-shortener-api";

    private User user;

    @BeforeEach
    void setUp() {

        user = mock(User.class);

        when(user.getId()).thenReturn(42L);
        when(user.getEmail()).thenReturn(
                "user@example.com"
        );
        when(user.getRole()).thenReturn("USER");
    }

    @Test
    void shouldGenerateSignedAccessTokenWithRequiredClaims()
            throws Exception {

        JwtService service = new JwtService(
                APP_SECRET,
                ISSUER,
                AUDIENCE,
                1800
        );

        String token = service.generateToken(user);

        SignedJWT signedJwt =
                SignedJWT.parse(token);

        assertEquals(
                JWSAlgorithm.HS256,
                signedJwt.getHeader().getAlgorithm()
        );

        assertTrue(
                signedJwt.verify(
                        new MACVerifier(
                                APP_SECRET.getBytes(
                                        StandardCharsets.UTF_8
                                )
                        )
                )
        );

        JWTClaimsSet claims =
                signedJwt.getJWTClaimsSet();

        assertEquals(
                ISSUER,
                claims.getIssuer()
        );

        assertEquals(
                List.of(AUDIENCE),
                claims.getAudience()
        );

        assertEquals(
                "42",
                claims.getSubject()
        );

        assertEquals(
                "user@example.com",
                claims.getStringClaim("email")
        );

        assertEquals(
                "USER",
                claims.getStringClaim("role")
        );

        assertEquals(
                "access",
                claims.getStringClaim("token_type")
        );

        assertNotNull(claims.getIssueTime());
        assertNotNull(claims.getExpirationTime());

        assertEquals(
                1800,
                Duration.between(
                        claims.getIssueTime().toInstant(),
                        claims.getExpirationTime().toInstant()
                ).getSeconds()
        );

        assertDoesNotThrow(
                () -> UUID.fromString(
                        claims.getJWTID()
                )
        );
    }

    @Test
    void decoderShouldAcceptCorrectAudience() {

        JwtService service = new JwtService(
                APP_SECRET,
                ISSUER,
                AUDIENCE,
                1800
        );

        SecurityConfig securityConfig =
                new SecurityConfig();

        JwtDecoder decoder =
                securityConfig.appJwtDecoder(
                        APP_SECRET,
                        OTP_SECRET,
                        ISSUER,
                        AUDIENCE
                );

        Jwt decoded =
                decoder.decode(
                        service.generateToken(user)
                );

        assertEquals(
                "42",
                decoded.getSubject()
        );

        assertEquals(
                List.of(AUDIENCE),
                decoded.getAudience()
        );

        assertEquals(
                "access",
                decoded.getClaimAsString(
                        "token_type"
                )
        );
    }

    @Test
    void decoderShouldRejectWrongAudience() {

        JwtService wrongAudienceService =
                new JwtService(
                        APP_SECRET,
                        ISSUER,
                        "another-api",
                        1800
                );

        SecurityConfig securityConfig =
                new SecurityConfig();

        JwtDecoder decoder =
                securityConfig.appJwtDecoder(
                        APP_SECRET,
                        OTP_SECRET,
                        ISSUER,
                        AUDIENCE
                );

        String token =
                wrongAudienceService.generateToken(user);

        assertThrows(
                JwtException.class,
                () -> decoder.decode(token)
        );
    }

    @Test
    void shouldRejectUnsafeJwtConfiguration() {

        assertThrows(
                IllegalStateException.class,
                () -> new JwtService(
                        "short-secret",
                        ISSUER,
                        AUDIENCE,
                        1800
                )
        );

        assertThrows(
                IllegalStateException.class,
                () -> new JwtService(
                        APP_SECRET,
                        "",
                        AUDIENCE,
                        1800
                )
        );

        assertThrows(
                IllegalStateException.class,
                () -> new JwtService(
                        APP_SECRET,
                        ISSUER,
                        "",
                        1800
                )
        );

        assertThrows(
                IllegalStateException.class,
                () -> new JwtService(
                        APP_SECRET,
                        ISSUER,
                        AUDIENCE,
                        7200
                )
        );
    }
}