package com.acme.ordermanagement.order;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class OrderQueryRepository {

    private static final String OPTIMIZED_QUERY = """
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
        long queries = 1;
        List<OrderRow> allOrders = jdbcTemplate.query("""
                SELECT id, customer_id, created_at, status
                  FROM purchase_orders
                """, (rs, rowNum) -> new OrderRow(
                rs.getLong("id"),
                rs.getLong("customer_id"),
                rs.getObject("created_at", LocalDateTime.class),
                rs.getString("status")));

        List<OrderRow> selectedOrders = allOrders.stream()
                .filter(order -> order.customerId() == customerId)
                .sorted(Comparator.comparing(OrderRow::createdAt).reversed())
                .limit(limit)
                .toList();

        List<OrderSummary> summaries = new ArrayList<>(selectedOrders.size());
        for (OrderRow order : selectedOrders) {
            String customerName = jdbcTemplate.queryForObject(
                    "SELECT name FROM customers WHERE id = ?", String.class, order.customerId());
            queries++;

            List<OrderItemRow> items = jdbcTemplate.query("""
                    SELECT product_id, quantity
                      FROM order_items
                     WHERE order_id = ?
                    """, (rs, rowNum) -> new OrderItemRow(
                    rs.getLong("product_id"), rs.getInt("quantity")), order.id());
            queries++;

            BigDecimal total = BigDecimal.ZERO;
            for (OrderItemRow item : items) {
                ProductRow product = jdbcTemplate.queryForObject("""
                        SELECT id, price
                          FROM products
                         WHERE id = ?
                        """, (rs, rowNum) -> new ProductRow(
                        rs.getLong("id"), rs.getBigDecimal("price")), item.productId());
                queries++;
                total = total.add(product.price().multiply(BigDecimal.valueOf(item.quantity())));
            }

            summaries.add(new OrderSummary(
                    order.id(), order.customerId(), customerName, order.createdAt(), order.status(),
                    total, items.size()));
        }
        return new QueryResult(List.copyOf(summaries), queries);
    }

    QueryResult findOptimized(long customerId, int limit) {
        List<OrderSummary> summaries = jdbcTemplate.query(
                OPTIMIZED_QUERY, this::mapOrderSummary, customerId, limit);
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
