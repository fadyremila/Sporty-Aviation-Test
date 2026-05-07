package com.sportygroup.aviation.domain;

import java.time.Instant;

public record AirportResponse(
        String icao,
        String iata,
        String name,
        String city,
        String state,
        String country,
        Double latitude,
        Double longitude,
        Integer elevationM,
        String provider,
        boolean cached,
        boolean stale,
        Instant fetchedAt
) {
}
