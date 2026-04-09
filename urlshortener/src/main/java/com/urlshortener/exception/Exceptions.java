package com.urlshortener.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

// ─────────────────────────────────────────────────────────────────────────────
// Domain exceptions – each maps to an HTTP status via @ResponseStatus or the
// global exception handler.
// ─────────────────────────────────────────────────────────────────────────────

/** Thrown when a requested short code cannot be found in DB or cache. */
@ResponseStatus(HttpStatus.NOT_FOUND)
class UrlNotFoundException extends RuntimeException {
    public UrlNotFoundException(String shortCode) {
        super("Short URL not found: " + shortCode);
    }
}

/** Thrown when a short link has passed its expiry date/time. */
@ResponseStatus(HttpStatus.GONE)
class UrlExpiredException extends RuntimeException {
    public UrlExpiredException(String shortCode) {
        super("Short URL has expired: " + shortCode);
    }
}

/** Thrown when a requested custom alias is already taken. */
@ResponseStatus(HttpStatus.CONFLICT)
class AliasAlreadyExistsException extends RuntimeException {
    public AliasAlreadyExistsException(String alias) {
        super("Custom alias already taken: " + alias);
    }
}

/** Thrown when rate limit is exceeded for an IP. */
@ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
class RateLimitExceededException extends RuntimeException {
    public RateLimitExceededException(String ip) {
        super("Rate limit exceeded for IP: " + ip);
    }
}

/** Thrown if short-code generation hits max collision retries. */
@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
class CodeGenerationException extends RuntimeException {
    public CodeGenerationException(String msg) {
        super(msg);
    }
}
