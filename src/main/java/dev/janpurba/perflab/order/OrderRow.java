package dev.janpurba.perflab.order;

import java.time.LocalDateTime;

record OrderRow(long id, long customerId, LocalDateTime createdAt, String status) {
}
