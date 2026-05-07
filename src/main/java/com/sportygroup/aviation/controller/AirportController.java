package com.sportygroup.aviation.controller;

import com.sportygroup.aviation.domain.AirportResponse;
import com.sportygroup.aviation.service.AirportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/airports")
@Validated
public class AirportController {

    private final AirportService service;

    public AirportController(AirportService service) {
        this.service = service;
    }

    @Operation(summary = "Get airport details by ICAO code")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Airport found (may be cached or stale — see body)"),
            @ApiResponse(responseCode = "400", description = "Invalid ICAO code"),
            @ApiResponse(responseCode = "404", description = "Airport not found"),
            @ApiResponse(responseCode = "429", description = "Rate limited"),
            @ApiResponse(responseCode = "502", description = "Upstream returned an error"),
            @ApiResponse(responseCode = "503", description = "Circuit breaker open")
    })
    @GetMapping("/{icao}")
    public AirportResponse getAirport(
            @Parameter(description = "Four-letter ICAO airport code", example = "KJFK")
            @PathVariable
            @NotBlank
            @Pattern(regexp = "^[A-Za-z]{4}$", message = "ICAO code must be exactly 4 letters")
            String icao) {
        return service.getAirport(icao);
    }
}
