package com.sportygroup.aviation.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;


@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class StaleCacheFallbackIT extends IntegrationTestBase {

    @DynamicPropertySource
    static void overrideRefreshAfter(DynamicPropertyRegistry r) {
        r.add("airport-cache.refresh-after", () -> "0s");
        r.add("resilience4j.retry.instances.aviationWeather.max-attempts", () -> 1);
    }

    @Test
    @DisplayName("Refresh fails — serves stale cached value with stale=true")
    void servesStaleWhenRefreshFails() {
        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .inScenario("stale").whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(JFK_BODY))
                .willSetStateTo("upstream-broken"));

        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .inScenario("stale").whenScenarioStateIs("upstream-broken")
                .willReturn(aResponse().withStatus(500)));

        // Call 1: success, cache populated.
        client.get().uri("/api/v1/airports/KJFK").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.cached").isEqualTo(false)
                .jsonPath("$.stale").isEqualTo(false);

        // Call 2: cache exists but is refresh-eligible (refresh-after=0). Refresh attempts,
        // upstream returns 500. Service serves stale cache instead of 502.
        client.get().uri("/api/v1/airports/KJFK").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.icao").isEqualTo("KJFK")
                .jsonPath("$.cached").isEqualTo(true)
                .jsonPath("$.stale").isEqualTo(true);

        wireMock.verify(2, WireMock.getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    @Test
    @DisplayName("404 from upstream is NOT eligible for stale fallback")
    void notFoundIsNotEligibleForStaleFallback() {
        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .inScenario("404-fallback").whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(JFK_BODY))
                .willSetStateTo("airport-removed"));

        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .inScenario("404-fallback").whenScenarioStateIs("airport-removed")
                .willReturn(aResponse().withStatus(404)));

        client.get().uri("/api/v1/airports/KJFK").exchange().expectStatus().isOk();

        // Refresh returns 404 — cache evicted, NOT served as stale.
        client.get().uri("/api/v1/airports/KJFK").exchange().expectStatus().isNotFound();
    }
}
