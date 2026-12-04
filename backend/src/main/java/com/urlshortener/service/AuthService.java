package com.urlshortener.service;

import com.urlshortener.dto.AuthRequest;
import com.urlshortener.dto.AuthResponse;

import com.urlshortener.entity.User;

import com.urlshortener.repository.ConsumedTokenRepository;

import com.urlshortener.security.JwtService;

import org.springframework.http.HttpStatus;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final UserService userService;

    private final OtpVerificationService otpVerificationService;

    private final ConsumedTokenRepository consumedTokenRepository;

    private final JwtService jwtService;

    public AuthService(

            UserService userService,

            OtpVerificationService otpVerificationService,

            ConsumedTokenRepository consumedTokenRepository,

            JwtService jwtService) {

        this.userService = userService;

        this.otpVerificationService = otpVerificationService;

        this.consumedTokenRepository = consumedTokenRepository;

        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse signup(AuthRequest request) {

        var verified = otpVerificationService.verifyToken(

                request.verificationToken(),

                "signup"
        );

        consumeVerificationToken(verified);

        User user = userService.registerUser(
                verified.email()
        );

        return createAuthResponse(
                user,
                "Account created successfully"
        );
    }

    @Transactional
    public AuthResponse signin(AuthRequest request) {

        var verified = otpVerificationService.verifyToken(

                request.verificationToken(),

                "signin"
        );

        consumeVerificationToken(verified);

        User user = userService.getUserForSignin(
                verified.email()
        );

        return createAuthResponse(
                user,
                "Signed in successfully"
        );
    }

    private void consumeVerificationToken(

            OtpVerificationService.VerifiedEmail verified) {

        boolean consumed = consumedTokenRepository.consume(

                verified.tokenHash(),

                verified.expiresAt()
        );

        if (!consumed) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "Verification token has already been used"
            );
        }
    }

    private AuthResponse createAuthResponse(

            User user,

            String message) {

        String accessToken = jwtService.generateToken(user);

        return new AuthResponse(

                message,

                accessToken,

                "Bearer",

                jwtService.getExpirationSeconds(),

                user.getId(),

                user.getEmail(),

                user.getRole()
        );
    }
}