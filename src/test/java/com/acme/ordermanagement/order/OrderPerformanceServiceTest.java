package com.acme.ordermanagement.order;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = "app.seed.orders=500")
class OrderPerformanceServiceTest {

    @Autowired
    private OrderPerformanceService service;

    @BeforeEach
    void clearCache() {
        service.clearCache();
    }

    @Test
    void optimizedQueryReturnsTheSameBusinessResultWithFewerQueries() {
        PerformanceResponse baseline = service.baseline(1, 5);
        PerformanceResponse optimized = service.optimized(1, 5);

        assertThat(optimized.orders()).isEqualTo(baseline.orders());
        assertThat(baseline.databaseQueries()).isGreaterThan(optimized.databaseQueries());
        assertThat(optimized.databaseQueries()).isEqualTo(1);
        assertThat(optimized.cacheStatus()).isEqualTo("MISS");
    }

    @Test
    void repeatedOptimizedRequestIsServedFromCacheWithoutDatabaseQueries() {
        PerformanceResponse first = service.optimized(2, 5);
        PerformanceResponse second = service.optimized(2, 5);

        assertThat(first.cacheStatus()).isEqualTo("MISS");
        assertThat(first.databaseQueries()).isEqualTo(1);
        assertThat(second.cacheStatus()).isEqualTo("HIT");
        assertThat(second.databaseQueries()).isZero();
        assertThat(second.orders()).isEqualTo(first.orders());
    }
}
