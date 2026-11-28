package com.acme.ordermanagement.order;

import com.acme.ordermanagement.config.CacheConfig;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

@Service
public class OrderPerformanceService {

    private final OrderQueryRepository repository;
    private final Cache orderSummariesCache;
    private final MeterRegistry meterRegistry;

    OrderPerformanceService(
            OrderQueryRepository repository,
            CacheManager cacheManager,
            MeterRegistry meterRegistry) {
        this.repository = repository;
        this.orderSummariesCache = Objects.requireNonNull(
                cacheManager.getCache(CacheConfig.ORDER_SUMMARIES_CACHE));
        this.meterRegistry = meterRegistry;
    }

    public PerformanceResponse baseline(long customerId, int limit) {
        return execute("baseline", customerId, limit, "NOT_APPLICABLE",
                () -> repository.findBaseline(customerId, limit));
    }

    public PerformanceResponse optimized(long customerId, int limit) {
        String key = customerId + ":" + limit;
        QueryResult cached = orderSummariesCache.get(key, QueryResult.class);
        if (cached != null) {
            QueryResult cacheHit = new QueryResult(cached.orders(), 0);
            return execute("optimized", customerId, limit, "HIT", () -> cacheHit);
        }

        PerformanceResponse response = execute("optimized", customerId, limit, "MISS",
                () -> repository.findOptimized(customerId, limit));
        orderSummariesCache.put(key, new QueryResult(response.orders(), response.databaseQueries()));
        return response;
    }

    public void clearCache() {
        orderSummariesCache.clear();
    }

    private PerformanceResponse execute(
            String strategy,
            long customerId,
            int limit,
            String cacheStatus,
            QueryOperation operation) {
        long start = System.nanoTime();
        QueryResult result = operation.run();
        long durationNanos = System.nanoTime() - start;

        Timer.builder("ordermanagement.order.summary")
                .description("Order summary execution time by implementation strategy")
                .tag("strategy", strategy)
                .tag("cache", cacheStatus.toLowerCase(Locale.ROOT))
                .register(meterRegistry)
                .record(durationNanos, TimeUnit.NANOSECONDS);

        meterRegistry.counter("ordermanagement.database.queries", "strategy", strategy)
                .increment(result.databaseQueries());

        return new PerformanceResponse(
                strategy,
                customerId,
                limit,
                result.databaseQueries(),
                durationNanos / 1_000_000.0,
                cacheStatus,
                result.orders());
    }

    @FunctionalInterface
    private interface QueryOperation {
        QueryResult run();
    }
}
