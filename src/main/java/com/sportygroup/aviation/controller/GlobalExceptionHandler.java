package com.sportygroup.aviation.controller;

import com.sportygroup.aviation.domain.ErrorResponse;
import com.sportygroup.aviation.exception.AirportNotFoundException;
import com.sportygroup.aviation.exception.UpstreamRateLimitedException;
import com.sportygroup.aviation.exception.UpstreamServiceException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

/**
 * Maps exceptions to HTTP responses. The 502 / 503 split is deliberate: 502 means the upstream
 * is broken; 503 means we are deliberately not calling the upstream (circuit open). Same
 * severity to the user, very different operational signal.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AirportNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(AirportNotFoundException ex, HttpServletRequest req) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleValidation(ConstraintViolationException ex, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler({ UpstreamRateLimitedException.class, RequestNotPermitted.class })
    public ResponseEntity<ErrorResponse> handleRateLimited(RuntimeException ex, HttpServletRequest req) {
        log.warn("Rate limit hit type={} path={}", ex.getClass().getSimpleName(), req.getRequestURI());
        return build(HttpStatus.TOO_MANY_REQUESTS,
                "Too many requests. Please retry shortly.", req.getRequestURI());
    }

    @ExceptionHandler(CallNotPermittedException.class)
    public ResponseEntity<ErrorResponse> handleCircuitOpen(CallNotPermittedException ex, HttpServletRequest req) {
        log.warn("Circuit breaker open path={}", req.getRequestURI());
        return build(HttpStatus.SERVICE_UNAVAILABLE,
                "Upstream temporarily unavailable. Please retry shortly.", req.getRequestURI());
    }

    @ExceptionHandler(UpstreamServiceException.class)
    public ResponseEntity<ErrorResponse> handleUpstream(UpstreamServiceException ex, HttpServletRequest req) {
        log.warn("Upstream failed path={} message={}", req.getRequestURI(), ex.getMessage());
        return build(HttpStatus.BAD_GATEWAY,
                "Upstream returned an error. Please retry shortly.", req.getRequestURI());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(Exception ex, HttpServletRequest req) {
        log.error("Unhandled exception path={}", req.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error.", req.getRequestURI());
    }

    private static ResponseEntity<ErrorResponse> build(HttpStatus status, String message, String path) {
        return ResponseEntity.status(status).body(new ErrorResponse(
                Instant.now(), status.value(), status.getReasonPhrase(), message, path));
    }
}
