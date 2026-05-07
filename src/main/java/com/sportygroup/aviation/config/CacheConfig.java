package com.sportygroup.aviation.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AirportCacheProperties.class)
public class CacheConfig {

    public static final String AIRPORTS = "airports";

    @Bean
    public CacheManager cacheManager(AirportCacheProperties props) {
        CaffeineCacheManager mgr = new CaffeineCacheManager(AIRPORTS);
        mgr.setCaffeine(Caffeine.newBuilder()
                .maximumSize(props.maximumSize())
                .expireAfterWrite(props.expireAfterWrite())
                .recordStats());
        return mgr;
    }
}
