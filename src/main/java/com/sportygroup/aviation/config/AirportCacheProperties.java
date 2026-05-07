package com.sportygroup.aviation.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "airport-cache")
public record AirportCacheProperties(
        @Min(1) long maximumSize,
        @NotNull Duration expireAfterWrite,
        @NotNull Duration refreshAfter
) {
    public AirportCacheProperties {
        if (refreshAfter != null && expireAfterWrite != null
                && refreshAfter.compareTo(expireAfterWrite) > 0) {
            throw new IllegalArgumentException(
                    "airport-cache.refresh-after must be <= airport-cache.expire-after-write");
        }
    }
}
