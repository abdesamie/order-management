package com.acme.ordermanagement.order;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class OrderQueryRepository {

    private static final String ORDER_SUMMARY_QUERY = """
            SELECT o.id AS order_id,
                   c.id AS customer_id,
                   c.name AS customer_name,
                   o.created_at,
                   o.status,
                   SUM(oi.quantity * p.price) AS total_amount,
                   COUNT(oi.id) AS item_count
              FROM purchase_orders o
              JOIN customers c ON c.id = o.customer_id
              JOIN order_items oi ON oi.order_id = o.id
              JOIN products p ON p.id = oi.product_id
             WHERE o.customer_id = ?
             GROUP BY o.id, c.id, c.name, o.created_at, o.status
             ORDER BY o.created_at DESC
             LIMIT ?
            """;

    private final JdbcTemplate jdbcTemplate;

    OrderQueryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    QueryResult findBaseline(long customerId, int limit) {
        List<OrderSummary> summaries = jdbcTemplate.query(
                ORDER_SUMMARY_QUERY, this::mapOrderSummary, customerId, limit);
        return new QueryResult(List.copyOf(summaries), 1);
    }

    private OrderSummary mapOrderSummary(ResultSet rs, int rowNum) throws SQLException {
        return new OrderSummary(
                rs.getLong("order_id"),
                rs.getLong("customer_id"),
                rs.getString("customer_name"),
                rs.getObject("created_at", LocalDateTime.class),
                rs.getString("status"),
                rs.getBigDecimal("total_amount"),
                rs.getLong("item_count"));
    }
}
