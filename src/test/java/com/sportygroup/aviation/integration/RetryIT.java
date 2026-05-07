package com.sportygroup.aviation.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class RetryIT extends IntegrationTestBase {

    @Test
    @DisplayName("500 then 200 — retry recovers")
    void retryRecovers() {
        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .inScenario("retry").whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(500))
                .willSetStateTo("recovered"));

        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .inScenario("retry").whenScenarioStateIs("recovered")
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(JFK_BODY)));

        client.get().uri("/api/v1/airports/KJFK").exchange().expectStatus().isOk();
        wireMock.verify(2, WireMock.getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    @Test
    @DisplayName("404 — not retried")
    void notFoundDoesNotRetry() {
        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .willReturn(aResponse().withStatus(404)));

        client.get().uri("/api/v1/airports/ZZZZ").exchange().expectStatus().isNotFound();
        wireMock.verify(1, WireMock.getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }
}
