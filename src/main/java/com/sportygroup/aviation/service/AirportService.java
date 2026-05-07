package com.sportygroup.aviation.service;

import com.sportygroup.aviation.config.AirportCacheProperties;
import com.sportygroup.aviation.config.CacheConfig;
import com.sportygroup.aviation.domain.Airport;
import com.sportygroup.aviation.domain.AirportCacheEntry;
import com.sportygroup.aviation.domain.AirportResponse;
import com.sportygroup.aviation.exception.AirportNotFoundException;
import com.sportygroup.aviation.exception.UpstreamRateLimitedException;
import com.sportygroup.aviation.exception.UpstreamServiceException;
import com.sportygroup.aviation.provider.AirportDataProvider;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class AirportService {

    private static final Logger log = LoggerFactory.getLogger(AirportService.class);

    private final AirportDataProvider provider;
    private final Cache cache;
    private final Duration refreshAfter;
    private final ConcurrentHashMap<String, LockRef> keyLocks = new ConcurrentHashMap<>();

    public AirportService(AirportDataProvider provider,
                          CacheManager cacheManager,
                          AirportCacheProperties cacheProps) {
        this.provider = provider;
        this.cache = Objects.requireNonNull(cacheManager.getCache(CacheConfig.AIRPORTS),
                "Required cache '" + CacheConfig.AIRPORTS + "' is not configured");
        this.refreshAfter = cacheProps.refreshAfter();
    }

    public AirportResponse getAirport(String icao) {
        String key = icao.toUpperCase(Locale.ROOT);

        // Fast path: fresh cache hit, no lock.
        AirportCacheEntry cached = cache.get(key, AirportCacheEntry.class);
        if (cached != null && !shouldRefresh(cached)) {
            return toResponse(cached.airport(), true, false, cached.fetchedAt());
        }

        // Slow path: missing or stale-eligible. Coordinate via per-key lock.
        LockRef lockRef = acquireLock(key);
        try {
            synchronized (lockRef.mutex) {
                // Re-check after acquiring the lock — another thread may have refreshed.
                cached = cache.get(key, AirportCacheEntry.class);
                if (cached != null && !shouldRefresh(cached)) {
                    return toResponse(cached.airport(), true, false, cached.fetchedAt());
                }

                try {
                    Airport fresh = provider.fetchAirport(key);
                    AirportCacheEntry entry = new AirportCacheEntry(fresh, Instant.now());
                    cache.put(key, entry);
                    return toResponse(fresh, false, false, entry.fetchedAt());

                } catch (AirportNotFoundException nf) {
                    // 404 is a definitive answer; evict any stale entry and surface.
                    cache.evict(key);
                    throw nf;

                } catch (RuntimeException ex) {
                    // Stale-cache fallback: if we have a still-within-TTL cached entry AND
                    // the failure is a resilience-level failure, serve stale rather than 502.
                    if (cached != null && isResilienceFailure(ex)) {
                        log.warn("Serving stale cache icao={} reason={}", key, ex.getClass().getSimpleName());
                        return toResponse(cached.airport(), true, true, cached.fetchedAt());
                    }
                    throw ex;
                }
            }
        } finally {
            releaseLock(key, lockRef);
        }
    }

    private boolean shouldRefresh(AirportCacheEntry entry) {
        if (entry.fetchedAt() == null) return true;
        return Duration.between(entry.fetchedAt(), Instant.now()).compareTo(refreshAfter) >= 0;
    }

    /** 404 is NOT here — it's a definitive answer, not "we couldn't reach upstream." */
    private boolean isResilienceFailure(RuntimeException ex) {
        return ex instanceof UpstreamServiceException
                || ex instanceof UpstreamRateLimitedException
                || ex instanceof CallNotPermittedException
                || ex instanceof RequestNotPermitted;
    }

    private AirportResponse toResponse(Airport a, boolean cached, boolean stale, Instant fetchedAt) {
        return new AirportResponse(
                a.icao(), a.iata(), a.name(), a.city(), a.state(), a.country(),
                a.latitude(), a.longitude(), a.elevationM(),
                provider.name(), cached, stale, fetchedAt);
    }



    private LockRef acquireLock(String icao) {
        return keyLocks.compute(icao, (k, existing) -> {
            LockRef lock = (existing != null) ? existing : new LockRef();
            lock.refCount.incrementAndGet();
            return lock;
        });
    }

    private void releaseLock(String icao, LockRef lockRef) {
        keyLocks.computeIfPresent(icao, (k, existing) -> {
            if (existing != lockRef) return existing;
            return existing.refCount.decrementAndGet() <= 0 ? null : existing;
        });
    }

    private static final class LockRef {
        final Object mutex = new Object();
        final AtomicInteger refCount = new AtomicInteger(0);
    }
}
