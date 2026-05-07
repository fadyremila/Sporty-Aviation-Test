# Aviation API Wrapper

A Spring Boot service that wraps the [aviationweather.gov](https://aviationweather.gov/data/api/)
airport endpoint with caching, resilience, and stale-cache fallback.

```
GET /api/v1/airports/KJFK
→ 200 OK
{
  "icao": "KJFK",
  "iata": "JFK",
  "name": "JOHN F KENNEDY INTL",
  "country": "US",
  "state": "NY",
  "latitude": 40.6398,
  "longitude": -73.7787,
  "elevationM": 13,
  "provider": "aviationweather.gov",
  "cached": false,
  "stale": false,
  "fetchedAt": "2026-05-07T10:00:00Z"
}
```

## Run

```bash
mvn spring-boot:run
```


## Tests

```bash
mvn test
```

### Stale-cache fallback

Two-threshold cache:
- `expire-after-write` (7 days) — hard TTL.
- `refresh-after` (6 hours) — soft age. Older entries trigger a refresh on access.

When a refresh fails for a resilience reason (5xx, transport error, breaker open, rate
limit) **and** the cached entry is still within hard TTL, the cached value is served with
`stale=true` instead of returning 502. A definitive 404 is **not** eligible — that would mean
serving wrong data.

This is the headline resilience feature: a brief upstream outage produces stale-flagged
successful responses for already-cached airports rather than user-visible failures.

### Per-key locking

`AirportService` uses a `ConcurrentHashMap<String, LockRef>` with reference counting for
per-ICAO mutual exclusion on the slow path (cache miss or stale-eligible). Without this, N
concurrent requests for the same uncached ICAO would generate N upstream calls. The 50-thread
test in `CacheIT` verifies exactly 1 upstream call is produced.

The fast path (fresh cache hit) is lock-free.

### Resilience layering

On `AviationWeatherProvider.fetchAirport`:
1. **`@RateLimiter`** (95/min) — local self-cap leaving headroom under upstream's 100/min.
2. **`@CircuitBreaker`** (50% threshold over 20-call window, 30s open) — protects from
   sustained failure.
3. **`@Retry`** (3 attempts, exponential backoff) — recovers from transient blips. Ignores
   `AirportNotFoundException`, `UpstreamRateLimitedException`, `RequestNotPermitted`,
   `CallNotPermittedException`.

### Error mapping

| Cause | HTTP | Notes |
|---|---|---|
| Invalid ICAO | 400 | |
| Airport doesn't exist | 404 | |
| Upstream 429 / local rate limit | 429 | |
| Upstream 5xx / transport (no stale fallback) | **502** | Upstream is broken |
| Circuit breaker open (no stale fallback) | **503** | We're protecting upstream |

The 502/503 split distinguishes "upstream is failing" from "we are deliberately not calling
upstream right now." Same severity to the user, different operational signal.

## Configuration

All in `application.yml`:
- `airport-cache.{maximum-size,expire-after-write,refresh-after}`
- `aviation-weather.{base-url,airport-path,user-agent,connect-timeout,read-timeout}`
- `resilience4j.{retry,circuitbreaker,ratelimiter}.instances.aviationWeather.*`

The invariant `refresh-after ≤ expire-after-write` is enforced at startup by the
`AirportCacheProperties` record's compact constructor.
