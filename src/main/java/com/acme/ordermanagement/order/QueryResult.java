package com.acme.ordermanagement.order;

import java.util.List;

record QueryResult(List<OrderSummary> orders, long databaseQueries) {
}
