package com.sportygroup.aviation.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class HappyPathIT extends IntegrationTestBase {

    @Test
    @DisplayName("200 — happy path returns mapped response")
    void happyPath() {
        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(JFK_BODY)));

        client.get().uri("/api/v1/airports/KJFK").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.icao").isEqualTo("KJFK")
                .jsonPath("$.iata").isEqualTo("JFK")
                .jsonPath("$.country").isEqualTo("US")
                .jsonPath("$.cached").isEqualTo(false)
                .jsonPath("$.stale").isEqualTo(false)
                .jsonPath("$.fetchedAt").exists()
                .jsonPath("$.provider").isEqualTo("aviationweather.gov");
    }

    @Test
    @DisplayName("400 — invalid ICAO is rejected without calling upstream")
    void invalidIcao() {
        client.get().uri("/api/v1/airports/123").exchange()
                .expectStatus().isEqualTo(HttpStatus.BAD_REQUEST);
        wireMock.verify(0, WireMock.getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }
}
