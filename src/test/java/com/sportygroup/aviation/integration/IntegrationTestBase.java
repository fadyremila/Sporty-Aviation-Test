package com.sportygroup.aviation.integration;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

public abstract class IntegrationTestBase {

    protected static final String JFK_BODY = """
            [
              {
                "icaoId": "KJFK",
                "iataId": "JFK",
                "name": "JOHN F KENNEDY INTL",
                "country": "US",
                "state": "NY",
                "lat": 40.6398,
                "lon": -73.7787,
                "elev": 13
              }
            ]
            """;

    protected static WireMockServer wireMock;

    @LocalServerPort protected int port;
    @Autowired protected CacheManager cacheManager;
    @Autowired protected CircuitBreakerRegistry circuitBreakerRegistry;

    protected WebTestClient client;

    @BeforeAll
    static void startWireMock() {
        wireMock = new WireMockServer(wireMockConfig().dynamicPort());
        wireMock.start();
    }

    @AfterAll
    static void stopWireMock() {
        wireMock.stop();
    }

    @DynamicPropertySource
    static void overrideUpstreamUrl(DynamicPropertyRegistry r) {
        r.add("aviation-weather.base-url", () -> "http://localhost:" + wireMock.port());
    }

    @BeforeEach
    void resetState() {
        wireMock.resetAll();
        cacheManager.getCacheNames().forEach(n -> cacheManager.getCache(n).clear());
        circuitBreakerRegistry.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }
}
