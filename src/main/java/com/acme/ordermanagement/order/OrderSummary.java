package com.acme.ordermanagement.order;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderSummary(
        long orderId,
        long customerId,
        String customerName,
        LocalDateTime createdAt,
        String status,
        BigDecimal totalAmount,
        long itemCount) {
}
