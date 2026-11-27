package com.acme.ordermanagement.seed;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class DemoDataInitializer implements ApplicationRunner {

    private static final int CUSTOMER_COUNT = 100;
    private static final int PRODUCT_COUNT = 1_000;

    private final JdbcTemplate jdbcTemplate;
    private final int orderCount;
    private final boolean enabled;

    DemoDataInitializer(
            JdbcTemplate jdbcTemplate,
            @Value("${lab.seed.orders:5000}") int orderCount,
            @Value("${lab.seed.enabled:true}") boolean enabled) {
        this.jdbcTemplate = jdbcTemplate;
        this.orderCount = orderCount;
        this.enabled = enabled;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled || existingCustomers() > 0) {
            return;
        }
        insertCustomers();
        insertProducts();
        insertOrders();
        insertOrderItems();
    }

    private int existingCustomers() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM customers", Integer.class);
        return count == null ? 0 : count;
    }

    private void insertCustomers() {
        jdbcTemplate.batchUpdate("INSERT INTO customers (id, name) VALUES (?, ?)",
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int index) throws SQLException {
                        long id = index + 1L;
                        ps.setLong(1, id);
                        ps.setString(2, "Customer " + id);
                    }

                    @Override
                    public int getBatchSize() {
                        return CUSTOMER_COUNT;
                    }
                });
    }

    private void insertProducts() {
        jdbcTemplate.batchUpdate("INSERT INTO products (id, sku, name, price) VALUES (?, ?, ?, ?)",
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int index) throws SQLException {
                        long id = index + 1L;
                        ps.setLong(1, id);
                        ps.setString(2, "SKU-" + String.format("%05d", id));
                        ps.setString(3, "Product " + id);
                        ps.setBigDecimal(4, BigDecimal.valueOf(10_000 + (id % 250) * 1_000));
                    }

                    @Override
                    public int getBatchSize() {
                        return PRODUCT_COUNT;
                    }
                });
    }

    private void insertOrders() {
        LocalDateTime baseTime = LocalDateTime.of(2026, 1, 1, 0, 0);
        jdbcTemplate.batchUpdate("""
                INSERT INTO purchase_orders (id, customer_id, created_at, status)
                VALUES (?, ?, ?, ?)
                """, new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int index) throws SQLException {
                        long id = index + 1L;
                        ps.setLong(1, id);
                        ps.setLong(2, ((id - 1) % CUSTOMER_COUNT) + 1);
                        ps.setTimestamp(3, Timestamp.valueOf(baseTime.plusMinutes(id)));
                        ps.setString(4, id % 7 == 0 ? "PROCESSING" : "COMPLETED");
                    }

                    @Override
                    public int getBatchSize() {
                        return orderCount;
                    }
                });
    }

    private void insertOrderItems() {
        List<ItemPosition> items = new ArrayList<>(totalItemCount());
        long itemId = 1;
        for (long orderId = 1; orderId <= orderCount; orderId++) {
            for (int offset = 0; offset < itemsForOrder(orderId); offset++) {
                items.add(new ItemPosition(itemId++, orderId, offset));
            }
        }

        jdbcTemplate.batchUpdate("""
                INSERT INTO order_items (id, order_id, product_id, quantity)
                VALUES (?, ?, ?, ?)
                """, items, 1_000, (ps, item) -> {
                    ps.setLong(1, item.id());
                    ps.setLong(2, item.orderId());
                    ps.setLong(3, ((item.orderId() * 17 + item.offset() * 13) % PRODUCT_COUNT) + 1);
                    ps.setInt(4, (int) ((item.orderId() + item.offset()) % 4) + 1);
                });
    }

    private int totalItemCount() {
        int total = 0;
        for (int order = 1; order <= orderCount; order++) {
            total += itemsForOrder(order);
        }
        return total;
    }

    private int itemsForOrder(long orderId) {
        return 3 + (int) (orderId % 5);
    }

    private record ItemPosition(long id, long orderId, int offset) {
    }
}
