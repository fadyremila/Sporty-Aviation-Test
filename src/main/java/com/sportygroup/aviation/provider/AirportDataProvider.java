package com.sportygroup.aviation.provider;

import com.sportygroup.aviation.domain.Airport;


public interface AirportDataProvider {

    /**
     * Fetch airport details for the given (uppercased) ICAO code.
     *
     * @throws com.sportygroup.aviation.exception.AirportNotFoundException upstream returned 404
     * @throws com.sportygroup.aviation.exception.UpstreamRateLimitedException upstream returned 429
     * @throws com.sportygroup.aviation.exception.UpstreamServiceException transport or 5xx failure
     */
    Airport fetchAirport(String icao);

    /** Stable identifier surfaced in the public response. */
    String name();
}
