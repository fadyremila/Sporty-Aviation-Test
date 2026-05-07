package com.sportygroup.aviation.domain;

import java.time.Instant;


public record AirportCacheEntry(Airport airport, Instant fetchedAt) {
}
