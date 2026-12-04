package com.urlshortener.config;

import com.urlshortener.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.RegexRequestMatcher;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String SHORT_LINK_PATTERN =
            "^/(?!(?i:api|admin|auth|login|logout|signin|signup|register|health|actuator|"
            + "swagger|swagger-ui|docs|assets|static|error|dashboard|settings|analytics|"
            + "links|index|home)(?:\\?|$))[A-Za-z0-9_-]{1,32}(?:\\?.*)?$";

    @Bean
        public JwtDecoder appJwtDecoder(
                @Value("${app.jwt.secret}")
                String appSecret,

                @Value("${app.otp.jwt-secret}")
                String otpSecret,

                @Value("${app.jwt.issuer}")
                String issuer,

                @Value("${app.jwt.audience}")
                String audience) {

        if (appSecret.getBytes(
                StandardCharsets.UTF_8
        ).length < 32) {

                throw new IllegalStateException(
                        "APP_JWT_SECRET must be at least 32 bytes"
                );
        }

        if (appSecret.equals(otpSecret)) {
                throw new IllegalStateException(
                        "Application and OTP secrets must be different"
                );
        }

        if (audience == null || audience.isBlank()) {
                throw new IllegalStateException(
                        "Application JWT audience is required"
                );
        }

        SecretKeySpec key =
                new SecretKeySpec(
                        appSecret.getBytes(
                                StandardCharsets.UTF_8
                        ),
                        "HmacSHA256"
                );

        NimbusJwtDecoder decoder =
                NimbusJwtDecoder
                        .withSecretKey(key)
                        .macAlgorithm(
                                MacAlgorithm.HS256
                        )
                        .build();

        OAuth2TokenValidator<Jwt> issuerValidator =
                JwtValidators.createDefaultWithIssuer(
                        issuer
                );

        OAuth2TokenValidator<Jwt> audienceValidator =
                new JwtClaimValidator<List<String>>(
                        "aud",
                        audiences ->
                                audiences != null &&
                                audiences.contains(audience)
                );

        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        issuerValidator,
                        audienceValidator
                )
        );

        return decoder;
        }
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtDecoder appJwtDecoder,
            UserRepository userRepository) throws Exception {

        http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )

                .authorizeHttpRequests(auth -> auth

                        // Public authentication endpoints
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/auth/otp/request",
                                "/api/auth/otp/verify",
                                "/api/auth/signup",
                                "/api/auth/signin"
                        ).permitAll()

                        // Public short-link creation
                        .requestMatchers(HttpMethod.POST, "/api/v1/links")
                        .permitAll()

                        // Public health endpoints
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/health",
                                "/actuator/health"
                        ).permitAll()

                        // Administrator endpoints
                        .requestMatchers("/api/admin/**", "/actuator/**")
                        .hasRole("ADMIN")

                        // Public short-link redirects
                        .requestMatchers(
                                new RegexRequestMatcher(SHORT_LINK_PATTERN, "GET"),
                                new RegexRequestMatcher(SHORT_LINK_PATTERN, "HEAD")
                        ).permitAll()

                        .anyRequest().authenticated()
                )

                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt
                                .decoder(appJwtDecoder)
                                .jwtAuthenticationConverter(token -> {

                                    if (!"access".equals(token.getClaimAsString("token_type"))
                                            || token.getExpiresAt() == null
                                            || !token.getExpiresAt().isAfter(Instant.now())) {
                                        throw new InvalidBearerTokenException(
                                                "Invalid access token"
                                        );
                                    }

                                    Long userId;

                                    try {
                                        userId = Long.parseLong(token.getSubject());
                                    } catch (RuntimeException exception) {
                                        throw new InvalidBearerTokenException(
                                                "Invalid token subject"
                                        );
                                    }

                                    var user = userRepository.findById(userId)
                                            .orElseThrow(() ->
                                                    new InvalidBearerTokenException(
                                                            "User not found"
                                                    )
                                            );

                                    if (!"ACTIVE".equals(user.getStatus())) {
                                        throw new InvalidBearerTokenException(
                                                "Account is unavailable"
                                        );
                                    }

                                    return new JwtAuthenticationToken(
                                            token,
                                            List.of(new SimpleGrantedAuthority(
                                                    "ROLE_" + user.getRole()
                                            )),
                                            user.getId().toString()
                                    );
                                })
                        )
                )

                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, error) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json");
                            response.setHeader("WWW-Authenticate", "Bearer");

                            response.getWriter().write("""
                                    {
                                      "status": 401,
                                      "error": "Unauthorized",
                                      "message": "A valid access token is required"
                                    }
                                    """);
                        })

                        .accessDeniedHandler((request, response, error) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");

                            response.getWriter().write("""
                                    {
                                      "status": 403,
                                      "error": "Forbidden",
                                      "message": "Access denied"
                                    }
                                    """);
                        })
                );

        return http.build();
    }
}