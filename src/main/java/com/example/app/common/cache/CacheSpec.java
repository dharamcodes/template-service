package com.example.app.common.cache;

import java.time.Duration;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Declarative registry of bounded Caffeine caches managed by {@code CacheConfig}. */
@Getter
@RequiredArgsConstructor
public enum CacheSpec {
    USER_DETAILS(Names.USER_DETAILS, 5_000L, Duration.ofSeconds(5), false);

    private final String cacheName;
    private final long maximumSize;
    private final Duration ttl;
    private final boolean weightBounded;

    public static final class Names {
        public static final String USER_DETAILS = "userDetails";

        private Names() {}
    }
}
