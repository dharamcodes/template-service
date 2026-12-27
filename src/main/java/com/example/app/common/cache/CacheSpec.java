package com.example.app.common.cache;

import java.time.Duration;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Declarative registry of bounded Caffeine caches managed by {@code CacheConfig}. */
@Getter
@RequiredArgsConstructor
public enum CacheSpec {
    USER_DETAILS(Names.USER_DETAILS, 5_000L, Duration.ofSeconds(5), false),
    TENANT_MEMBERSHIPS(Names.TENANT_MEMBERSHIPS, 20_000L, Duration.ofMinutes(5), false),
    TRAFFIC_DEVICE_RULES(Names.TRAFFIC_DEVICE_RULES, 50_000L, Duration.ofMinutes(5), false);

    private final String cacheName;
    private final long maximumSize;
    private final Duration ttl;
    private final boolean weightBounded;

    public static final class Names {
        public static final String USER_DETAILS = "userDetails";
        public static final String TENANT_MEMBERSHIPS = "tenantMemberships";
        public static final String TRAFFIC_DEVICE_RULES = "trafficDeviceRules";

        private Names() {}
    }
}
