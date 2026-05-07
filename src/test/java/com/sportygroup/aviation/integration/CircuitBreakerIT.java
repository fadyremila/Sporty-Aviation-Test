package com.sportygroup.aviation.integration;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CircuitBreakerIT extends IntegrationTestBase {

    @Test
    @DisplayName("Sustained 500s open the circuit breaker")
    void breakerOpens() {
        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .willReturn(aResponse().withStatus(500)));


        for (int i = 0; i < 6; i++) {
            client.get().uri("/api/v1/airports/KAA" + (char) ('A' + i)).exchange()
                    .expectStatus().value(s ->
                            assertThat(s).isIn(HttpStatus.BAD_GATEWAY.value(),
                                    HttpStatus.SERVICE_UNAVAILABLE.value()));
        }

        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker("aviationWeather");
        assertThat(cb.getState()).isIn(CircuitBreaker.State.OPEN, CircuitBreaker.State.HALF_OPEN);
    }
}
