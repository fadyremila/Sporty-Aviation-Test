package com.sportygroup.aviation.domain;

/**
 * Internal airport data, provider-agnostic.
 */
public record Airport(
        String icao,
        String iata,
        String name,
        String city,
        String state,
        String country,
        Double latitude,
        Double longitude,
        Integer elevationM
) {
}
