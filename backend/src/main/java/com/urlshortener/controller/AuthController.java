package com.urlshortener.controller;

import com.urlshortener.dto.AuthRequest;
import com.urlshortener.dto.AuthResponse;
import com.urlshortener.dto.OtpRequest;
import com.urlshortener.dto.OtpVerifyRequest;

import com.urlshortener.service.AuthService;
import com.urlshortener.service.OtpClientService;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    private final OtpClientService otpClientService;

    public AuthController(

            AuthService authService,

            OtpClientService otpClientService) {

        this.authService = authService;

        this.otpClientService = otpClientService;
    }

    // ==========================================
    // REQUEST OTP
    // ==========================================

    @PostMapping("/otp/request")
    public ResponseEntity<JsonNode> requestOtp(

            @Valid @RequestBody OtpRequest request) {

        return otpClientService.requestOtp(request);
    }

    // ==========================================
    // VERIFY OTP
    // ==========================================

    @PostMapping("/otp/verify")
    public ResponseEntity<JsonNode> verifyOtp(

            @Valid @RequestBody OtpVerifyRequest request) {

        return otpClientService.verifyOtp(request);
    }

    // ==========================================
    // SIGNUP
    // ==========================================

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(

            @Valid @RequestBody AuthRequest request) {

        AuthResponse response = authService.signup(request);

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .header("Cache-Control", "no-store")

                .body(response);
    }

    // ==========================================
    // SIGNIN
    // ==========================================

    @PostMapping("/signin")
    public ResponseEntity<AuthResponse> signin(

            @Valid @RequestBody AuthRequest request) {

        AuthResponse response = authService.signin(request);

        return ResponseEntity

                .ok()

                .header("Cache-Control", "no-store")

                .body(response);
    }
}