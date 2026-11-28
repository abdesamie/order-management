package com.acme.ordermanagement.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Comparator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = "app.seed.orders=500")
class OrderPerformanceServiceTest {

    @Autowired
    private OrderPerformanceService service;

    @Test
    void baselineReportsNPlusOneQueriesAndReturnsRequestedOrders() {
        PerformanceResponse response = service.baseline(1, 5);

        assertThat(response.databaseQueries()).isEqualTo(31);
        assertThat(response.orders()).hasSize(5);
        assertThat(response.orders()).allSatisfy(order -> assertThat(order.customerId()).isEqualTo(1L));
        assertThat(response.orders()).isSortedAccordingTo(
                Comparator.comparing(OrderSummary::createdAt).reversed());
    }

    @Test
    void baselineHonorsTheRequestedLimitAndCustomer() {
        PerformanceResponse response = service.baseline(2, 2);

        assertThat(response.databaseQueries()).isEqualTo(15);
        assertThat(response.orders()).hasSize(2);
        assertThat(response.orders()).allSatisfy(order -> assertThat(order.customerId()).isEqualTo(2L));
    }
}
