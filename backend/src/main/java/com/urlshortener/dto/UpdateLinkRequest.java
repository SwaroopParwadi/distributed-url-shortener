package com.urlshortener.dto;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record UpdateLinkRequest(
        boolean titlePresent,
        String title,
        boolean expiryPresent,
        Instant expiresAt,
        Boolean active) {

    private static final Set<String> ALLOWED_FIELDS =
            Set.of(
                    "title",
                    "expiresAt",
                    "active"
            );

    public static UpdateLinkRequest fromJson(
            ObjectNode body) {

        if (body.isEmpty()) {
            throw badRequest(
                    "Provide at least one field to update"
            );
        }

        body.fieldNames().forEachRemaining(field -> {
            if (!ALLOWED_FIELDS.contains(field)) {
                throw badRequest(
                        "Unknown update field: " + field
                );
            }
        });

        String title =
                nullableText(
                        body.get("title"),
                        "title"
                );

        String expiryText =
                nullableText(
                        body.get("expiresAt"),
                        "expiresAt"
                );

        Instant expiresAt = null;

        if (expiryText != null) {
            try {
                expiresAt = Instant.parse(expiryText);
            } catch (DateTimeParseException exception) {
                throw badRequest(
                        "expiresAt must be an ISO-8601 timestamp"
                );
            }
        }

        JsonNode activeNode = body.get("active");

        if (activeNode != null &&
                !activeNode.isNull() &&
                !activeNode.isBoolean()) {

            throw badRequest(
                    "active must be a boolean"
            );
        }

        Boolean active = null;

        if (activeNode != null &&
                activeNode.isBoolean()) {

            active = activeNode.booleanValue();
        }

        return new UpdateLinkRequest(
                body.has("title"),
                title,
                body.has("expiresAt"),
                expiresAt,
                active
        );
    }

    private static String nullableText(
            JsonNode node,
            String field) {

        if (node == null || node.isNull()) {
            return null;
        }

        if (!node.isTextual()) {
            throw badRequest(
                    field + " must be a string or null"
            );
        }

        return node.textValue();
    }

    private static ResponseStatusException badRequest(
            String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }
}