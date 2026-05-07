package com.sportygroup.aviation.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CacheIT extends IntegrationTestBase {

    @Test
    @DisplayName("Second hit served from cache — cached=true")
    void positiveCacheHit() {
        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(JFK_BODY)));

        client.get().uri("/api/v1/airports/KJFK").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.cached").isEqualTo(false);

        client.get().uri("/api/v1/airports/KJFK").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.cached").isEqualTo(true)
                .jsonPath("$.stale").isEqualTo(false);

        // Case-insensitive — same cache entry.
        client.get().uri("/api/v1/airports/kjfk").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.cached").isEqualTo(true);

        wireMock.verify(1, WireMock.getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    /**
     * Cold-start cache stampede protection. With per-key locking, 50 concurrent cold misses
     * for the same ICAO must produce exactly 1 upstream call — not 50.
     */
    @Test
    @DisplayName("50 parallel cold misses — only 1 upstream call")
    void concurrentColdMissesAreCoalesced() throws Exception {
        wireMock.stubFor(get(urlPathEqualTo("/api/data/airport"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withFixedDelay(300)
                        .withBody(JFK_BODY)));

        int parallelism = 50;
        ExecutorService pool = Executors.newFixedThreadPool(parallelism);
        AtomicInteger ok = new AtomicInteger();

        try {
            CompletableFuture<?>[] futures = IntStream.range(0, parallelism)
                    .mapToObj(i -> CompletableFuture.runAsync(() -> {
                        client.get().uri("/api/v1/airports/KJFK").exchange().expectStatus().isOk();
                        ok.incrementAndGet();
                    }, pool))
                    .toArray(CompletableFuture[]::new);
            CompletableFuture.allOf(futures).get();
        } finally {
            pool.shutdown();
        }

        assertThat(ok.get()).isEqualTo(parallelism);
        wireMock.verify(1, WireMock.getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }
}
