package com.example.app.common.config;

import com.example.app.common.cache.CacheSpec;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        SimpleCacheManager manager = new SimpleCacheManager();
        List<CaffeineCache> caches = Arrays.stream(CacheSpec.values()).map(CacheConfig::buildCache).toList();
        manager.setCaches(caches);
        return manager;
    }

    private static CaffeineCache buildCache(CacheSpec spec) {
        Caffeine<Object, Object> builder = Caffeine.newBuilder().expireAfterWrite(spec.getTtl()).recordStats();
        if (spec.isWeightBounded()) {
            builder.maximumWeight(spec.getMaximumSize())
                    .weigher((_, value) -> value instanceof Collection<?> col ? Math.max(1, col.size()) : 1);
        } else {
            builder.maximumSize(spec.getMaximumSize());
        }
        return new CaffeineCache(spec.getCacheName(), builder.build());
    }
}
