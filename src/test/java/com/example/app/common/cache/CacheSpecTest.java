package com.example.app.common.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CacheSpecTest {

    @Test
    @DisplayName("All declarative CacheSpec entries define bounded positive limits and canonical names")
    void shouldDefineBoundedSpecsAndNames() {
        assertThat(CacheSpec.USER_DETAILS.getCacheName()).isEqualTo(CacheSpec.Names.USER_DETAILS);
        assertThat(CacheSpec.USER_DETAILS.isWeightBounded()).isFalse();
        assertThat(CacheSpec.USER_DETAILS.getTtl()).isLessThanOrEqualTo(Duration.ofSeconds(5));

        for (CacheSpec spec : CacheSpec.values()) {
            assertThat(spec.getCacheName()).isNotBlank();
            assertThat(spec.getMaximumSize()).isPositive();
            assertThat(spec.getTtl()).isGreaterThan(Duration.ZERO);
        }
    }
}
