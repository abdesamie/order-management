package com.acme.ordermanagement.order;

import java.util.List;

public record PerformanceResponse(
        long customerId,
        int limit,
        long databaseQueries,
        double durationMs,
        List<OrderSummary> orders) {
}
