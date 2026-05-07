package com.sportygroup.aviation.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.sportygroup.aviation.config.AviationWeatherProperties;
import com.sportygroup.aviation.domain.Airport;
import com.sportygroup.aviation.exception.AirportNotFoundException;
import com.sportygroup.aviation.exception.UpstreamRateLimitedException;
import com.sportygroup.aviation.exception.UpstreamServiceException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Adapter for {@code https://aviationweather.gov/api/data/airport}.
 *
 * <p>The Resilience4j annotations live here, on the public method the service calls. This is
 * the standard Spring AOP pattern: the proxy is invoked when crossing a bean boundary, so
 * placing all three annotations on this single method ensures every external call traverses
 * rate limiter → circuit breaker → retry → upstream.
 */
@Component
public class AviationWeatherProvider implements AirportDataProvider {

    private static final Logger log = LoggerFactory.getLogger(AviationWeatherProvider.class);
    private static final String NAME = "aviationweather.gov";

    private final WebClient webClient;
    private final AviationWeatherProperties props;

    public AviationWeatherProvider(WebClient aviationWeatherWebClient, AviationWeatherProperties props) {
        this.webClient = aviationWeatherWebClient;
        this.props = props;
    }

    @Override
    @RateLimiter(name = "aviationWeather")
    @CircuitBreaker(name = "aviationWeather")
    @Retry(name = "aviationWeather")
    public Airport fetchAirport(String icao) {
        try {
            JsonNode body = webClient.get()
                    .uri(uri -> uri.path(props.airportPath())
                            .queryParam("ids", icao)
                            .queryParam("format", "json")
                            .build())
                    .retrieve()
                    .onStatus(status(HttpStatus.NOT_FOUND),
                            r -> Mono.error(new AirportNotFoundException(icao)))
                    .onStatus(status(HttpStatus.TOO_MANY_REQUESTS),
                            r -> Mono.error(new UpstreamRateLimitedException("Upstream rate limit exceeded")))
                    .onStatus(HttpStatusCode::is5xxServerError,
                            r -> Mono.error(new UpstreamServiceException("Upstream 5xx: " + r.statusCode())))
                    .onStatus(HttpStatusCode::is4xxClientError,
                            r -> Mono.error(new UpstreamServiceException("Upstream 4xx: " + r.statusCode())))
                    .bodyToMono(JsonNode.class)
                    .block(Duration.ofSeconds(10));

            JsonNode first = unwrapFirst(body);
            if (first == null) {
                throw new AirportNotFoundException(icao);
            }
            return toAirport(first, icao);

        } catch (AirportNotFoundException | UpstreamRateLimitedException | UpstreamServiceException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            // WebClient transport failures (connect refused, timeout, DNS, etc.) funnel here.
            log.warn("Upstream transport failure icao={} message={}", icao, ex.getMessage());
            throw new UpstreamServiceException("Upstream transport failure: " + ex.getMessage(), ex);
        }
    }

    @Override
    public String name() {
        return NAME;
    }

    private static java.util.function.Predicate<HttpStatusCode> status(HttpStatus s) {
        return code -> code.value() == s.value();
    }

    /** Aviationweather has used both bare arrays and {@code data}-wrapped arrays. Accept either. */
    private JsonNode unwrapFirst(JsonNode body) {
        if (body == null || body.isNull() || body.isMissingNode()) return null;
        if (body.isArray()) return body.isEmpty() ? null : body.get(0);
        if (body.has("data") && body.get("data").isArray()) {
            JsonNode data = body.get("data");
            return data.isEmpty() ? null : data.get(0);
        }
        return body.fieldNames().hasNext() ? body : null;
    }

    private static Airport toAirport(JsonNode n, String fallbackIcao) {
        // Defensive field aliases — the upstream's schema has varied across versions.
        String icao = text(n, "icaoId", "icao");
        return new Airport(
                icao != null ? icao : fallbackIcao,
                text(n, "iataId", "iata"),
                text(n, "name", "site", "stationName"),
                text(n, "city", "municipality"),
                text(n, "state"),
                text(n, "country"),
                number(n, "lat", "latitude"),
                number(n, "lon", "longitude"),
                integer(n, "elev", "elevation", "elevationM")
        );
    }

    private static String text(JsonNode n, String... keys) {
        for (String k : keys) {
            JsonNode v = n.get(k);
            if (v != null && !v.isNull() && !v.asText().isBlank()) return v.asText();
        }
        return null;
    }

    private static Double number(JsonNode n, String... keys) {
        for (String k : keys) {
            JsonNode v = n.get(k);
            if (v != null && v.isNumber()) return v.asDouble();
        }
        return null;
    }

    private static Integer integer(JsonNode n, String... keys) {
        Double d = number(n, keys);
        return d == null ? null : d.intValue();
    }
}
