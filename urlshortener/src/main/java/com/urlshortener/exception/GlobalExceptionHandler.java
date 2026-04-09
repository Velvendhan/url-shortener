package com.urlshortener.exception;

import com.urlshortener.dto.UrlDto;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.stream.Collectors;

/**
 * Centralised exception → HTTP response mapping.
 * All unhandled exceptions are caught here so controllers stay clean.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // ── 404 ──────────────────────────────────────────────────────────────────
    @ExceptionHandler(UrlNotFoundException.class)
    public ResponseEntity<UrlDto.ErrorResponse> handleNotFound(
        UrlNotFoundException ex, HttpServletRequest req
    ) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), req);
    }

    // ── 410 Gone ─────────────────────────────────────────────────────────────
    @ExceptionHandler(UrlExpiredException.class)
    public ResponseEntity<UrlDto.ErrorResponse> handleExpired(
        UrlExpiredException ex, HttpServletRequest req
    ) {
        return build(HttpStatus.GONE, ex.getMessage(), req);
    }

    // ── 409 Conflict ─────────────────────────────────────────────────────────
    @ExceptionHandler(AliasAlreadyExistsException.class)
    public ResponseEntity<UrlDto.ErrorResponse> handleConflict(
        AliasAlreadyExistsException ex, HttpServletRequest req
    ) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), req);
    }

    // ── 429 Too Many Requests ────────────────────────────────────────────────
    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<UrlDto.ErrorResponse> handleRateLimit(
        RateLimitExceededException ex, HttpServletRequest req
    ) {
        return build(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), req);
    }

    // ── 400 Validation ───────────────────────────────────────────────────────
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<UrlDto.ErrorResponse> handleValidation(
        MethodArgumentNotValidException ex, HttpServletRequest req
    ) {
        String details = ex.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, details, req);
    }

    // ── 500 Catch-all ────────────────────────────────────────────────────────
    @ExceptionHandler(Exception.class)
    public ResponseEntity<UrlDto.ErrorResponse> handleAll(
        Exception ex, HttpServletRequest req
    ) {
        log.error("Unhandled exception at {}: {}", req.getRequestURI(), ex.getMessage(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error", req);
    }

    // ── helpers ──────────────────────────────────────────────────────────────
    private ResponseEntity<UrlDto.ErrorResponse> build(
        HttpStatus status, String message, HttpServletRequest req
    ) {
        return ResponseEntity.status(status).body(
            UrlDto.ErrorResponse.builder()
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message)
                .timestamp(Instant.now())
                .path(req.getRequestURI())
                .build()
        );
    }
}
