package com.acme.ordermanagement.order;

import java.util.List;

public record PerformanceResponse(
        String strategy,
        long customerId,
        int limit,
        long databaseQueries,
        double durationMs,
        String cacheStatus,
        List<OrderSummary> orders) {
}
