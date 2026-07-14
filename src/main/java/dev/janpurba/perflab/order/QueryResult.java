package dev.janpurba.perflab.order;

import java.util.List;

record QueryResult(List<OrderSummary> orders, long databaseQueries) {
}
