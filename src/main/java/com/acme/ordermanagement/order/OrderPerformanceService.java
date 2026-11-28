package com.acme.ordermanagement.order;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;

@Service
public class OrderPerformanceService {

    private final OrderQueryRepository repository;
    private final MeterRegistry meterRegistry;

    OrderPerformanceService(OrderQueryRepository repository, MeterRegistry meterRegistry) {
        this.repository = repository;
        this.meterRegistry = meterRegistry;
    }

    public PerformanceResponse baseline(long customerId, int limit) {
        return execute(customerId, limit, () -> repository.findBaseline(customerId, limit));
    }

    private PerformanceResponse execute(long customerId, int limit, QueryOperation operation) {
        long start = System.nanoTime();
        QueryResult result = operation.run();
        long durationNanos = System.nanoTime() - start;

        Timer.builder("ordermanagement.order.summary")
                .description("Order summary execution time")
                .tag("strategy", "baseline")
                .register(meterRegistry)
                .record(durationNanos, TimeUnit.NANOSECONDS);

        meterRegistry.counter("ordermanagement.database.queries", "strategy", "baseline")
                .increment(result.databaseQueries());

        return new PerformanceResponse(
                customerId,
                limit,
                result.databaseQueries(),
                durationNanos / 1_000_000.0,
                result.orders());
    }

    @FunctionalInterface
    private interface QueryOperation {
        QueryResult run();
    }
}
