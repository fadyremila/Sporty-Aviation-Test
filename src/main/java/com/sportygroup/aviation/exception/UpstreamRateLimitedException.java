package com.sportygroup.aviation.exception;


public class UpstreamRateLimitedException extends RuntimeException {
    public UpstreamRateLimitedException(String message) {
        super(message);
    }
}
