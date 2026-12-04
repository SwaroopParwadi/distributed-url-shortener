package com.urlshortener.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.http.converter.HttpMessageNotReadableException;

import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    GlobalExceptionHandler.class
            );

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleStatusException(

            ResponseStatusException exception) {

        int status = exception.getStatusCode().value();

        return ResponseEntity.status(status)

                .body(errorBody(
                        status,
                        exception.getReason()
                ));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(

            MethodArgumentNotValidException exception) {

        Map<String, String> fieldErrors =
                new LinkedHashMap<>();

        exception.getBindingResult()

                .getFieldErrors()

                .forEach(error ->

                        fieldErrors.put(
                                error.getField(),
                                error.getDefaultMessage()
                        )
                );

        Map<String, Object> response = errorBody(
                400,
                "Request validation failed"
        );

        response.put("fields", fieldErrors);

        return ResponseEntity.badRequest()
                .body(response);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleMalformedJson(

            HttpMessageNotReadableException exception) {

        return ResponseEntity.badRequest()

                .body(errorBody(
                        400,
                        "Invalid JSON request body"
                ));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDatabaseConflict(

            DataIntegrityViolationException exception) {

        return ResponseEntity

                .status(HttpStatus.CONFLICT)

                .body(errorBody(
                        409,
                        "The requested operation conflicts with existing data"
                ));
    }

    @ExceptionHandler({
            NoHandlerFoundException.class,
            NoResourceFoundException.class
    })
    public ResponseEntity<Map<String, Object>> handleNotFound(

            Exception exception) {

        return ResponseEntity

                .status(HttpStatus.NOT_FOUND)

                .body(errorBody(
                        404,
                        "Endpoint not found"
                ));
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMethodNotSupported(

            org.springframework.web.HttpRequestMethodNotSupportedException exception) {

        return ResponseEntity

                .status(HttpStatus.METHOD_NOT_ALLOWED)

                .body(errorBody(
                        405,
                        "HTTP method is not supported"
                ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpectedException(

            Exception exception) {

        log.error(
                "Unexpected backend failure: {}",
                exception.getClass().getSimpleName()
        );

        return ResponseEntity

                .status(HttpStatus.INTERNAL_SERVER_ERROR)

                .body(errorBody(
                        500,
                        "An unexpected server error occurred"
                ));
    }

    private Map<String, Object> errorBody(

            int status,

            String message) {

        Map<String, Object> response =
                new LinkedHashMap<>();

        response.put("timestamp", Instant.now().toString());

        response.put("status", status);

        response.put("message",
                message == null ? "Request failed" : message);

        return response;
    }
}