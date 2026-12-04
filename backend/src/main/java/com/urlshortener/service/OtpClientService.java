package com.urlshortener.service;

import com.urlshortener.dto.OtpRequest;
import com.urlshortener.dto.OtpVerifyRequest;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;

import org.springframework.stereotype.Service;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Map;

@Service
public class OtpClientService {

    private final RestClient otpRestClient;

    public OtpClientService(RestClient otpRestClient) {

        this.otpRestClient = otpRestClient;
    }

    public ResponseEntity<JsonNode> requestOtp(
            OtpRequest request) {

        return forward(
                "/api/email-otp/request",

                Map.of(
                        "email", normalizeEmail(request.email()),
                        "purpose", request.purpose()
                )
        );
    }

    public ResponseEntity<JsonNode> verifyOtp(
            OtpVerifyRequest request) {

        return forward(
                "/api/email-otp/verify",

                Map.of(
                        "email", normalizeEmail(request.email()),
                        "purpose", request.purpose(),
                        "code", request.code()
                )
        );
    }

    private ResponseEntity<JsonNode> forward(

            String endpoint,

            Map<String, String> body) {

        try {

            return otpRestClient.post()

                    .uri(endpoint)

                    .contentType(MediaType.APPLICATION_JSON)

                    .body(body)

                    .exchange((request, response) -> {

                        int status = response
                                .getStatusCode()
                                .value();

                        if (status >= 500) {

                            throw new ResponseStatusException(
                                    HttpStatus.SERVICE_UNAVAILABLE,
                                    "OTP service is temporarily unavailable"
                            );
                        }

                        JsonNode data = response.bodyTo(
                                JsonNode.class
                        );

                        if (data == null) {

                            throw new ResponseStatusException(
                                    HttpStatus.BAD_GATEWAY,
                                    "Empty response from OTP service"
                            );
                        }

                        return ResponseEntity
                            .status(status)
                            .header("Cache-Control", "no-store")
                            .body(data);
                    });

        } catch (ResourceAccessException exception) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Could not connect to OTP service"
            );
        }
    }

    private String normalizeEmail(String email) {

        return email.trim().toLowerCase(Locale.ROOT);
    }
}