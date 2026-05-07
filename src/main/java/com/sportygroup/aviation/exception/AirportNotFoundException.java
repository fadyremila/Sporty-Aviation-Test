package com.sportygroup.aviation.exception;

public class AirportNotFoundException extends RuntimeException {
    public AirportNotFoundException(String icao) {
        super("Airport not found: " + icao);
    }
}
