package com.urlshortener.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class PublicRateLimitFilter
        extends OncePerRequestFilter {

    private static final String OTP_REQUEST_PATH =
            "/api/auth/otp/request";

    private static final String LINK_CREATION_PATH =
            "/api/v1/links";

    private final IpRateLimiter rateLimiter;

    private final Rule otpRequestRule;

    private final Rule linkCreationRule;

    public PublicRateLimitFilter(
            IpRateLimiter rateLimiter,

            @Value(
                "${app.rate-limit.otp-request.limit:5}"
            )
            int otpRequestLimit,

            @Value(
                "${app.rate-limit.otp-request.window-seconds:600}"
            )
            long otpRequestWindowSeconds,

            @Value(
                "${app.rate-limit.link-creation.limit:30}"
            )
            int linkCreationLimit,

            @Value(
                "${app.rate-limit.link-creation.window-seconds:60}"
            )
            long linkCreationWindowSeconds) {

        this.rateLimiter = rateLimiter;

        this.otpRequestRule = new Rule(
                "otp-request",
                otpRequestLimit,
                Duration.ofSeconds(
                        otpRequestWindowSeconds
                )
        );

        this.linkCreationRule = new Rule(
                "link-creation",
                linkCreationLimit,
                Duration.ofSeconds(
                        linkCreationWindowSeconds
                )
        );
    }

    @Override
    protected boolean shouldNotFilter(
            HttpServletRequest request) {

        if (!HttpMethod.POST.matches(
                request.getMethod())) {

            return true;
        }

        String path = request.getRequestURI();

        return !OTP_REQUEST_PATH.equals(path)
                && !LINK_CREATION_PATH.equals(path);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        Rule rule =
                OTP_REQUEST_PATH.equals(
                        request.getRequestURI()
                )
                        ? otpRequestRule
                        : linkCreationRule;

        IpRateLimiter.Decision decision =
                rateLimiter.check(
                        rule.scope(),
                        request.getRemoteAddr(),
                        rule.limit(),
                        rule.window()
                );

        response.setHeader(
                "X-RateLimit-Limit",
                Integer.toString(
                        decision.limit()
                )
        );

        response.setHeader(
                "X-RateLimit-Remaining",
                Integer.toString(
                        decision.remaining()
                )
        );

        if (decision.allowed()) {
            filterChain.doFilter(
                    request,
                    response
            );

            return;
        }

        response.setStatus(429);

        response.setContentType(
                MediaType.APPLICATION_JSON_VALUE
        );

        response.setCharacterEncoding(
                "UTF-8"
        );

        response.setHeader(
                HttpHeaders.RETRY_AFTER,
                Long.toString(
                        decision.retryAfterSeconds()
                )
        );

        response.getWriter().write("""
                {
                  "status": 429,
                  "message": "Too many requests. Try again later."
                }
                """);
    }

    private record Rule(
            String scope,
            int limit,
            Duration window) {

        private Rule {
            if (
                limit < 1 ||
                window.isZero() ||
                window.isNegative()
            ) {
                throw new IllegalStateException(
                        "Rate-limit values must be positive"
                );
            }
        }
    }
}