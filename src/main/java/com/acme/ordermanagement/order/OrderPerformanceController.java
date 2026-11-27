package com.acme.ordermanagement.order;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Map;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/orders")
public class OrderPerformanceController {

    private final OrderPerformanceService service;

    OrderPerformanceController(OrderPerformanceService service) {
        this.service = service;
    }

    @GetMapping("/baseline")
    PerformanceResponse baseline(
            @RequestParam(defaultValue = "1") @Min(1) long customerId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return service.baseline(customerId, limit);
    }

    @GetMapping("/optimized")
    PerformanceResponse optimized(
            @RequestParam(defaultValue = "1") @Min(1) long customerId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return service.optimized(customerId, limit);
    }

    @DeleteMapping("/cache")
    Map<String, String> clearCache() {
        service.clearCache();
        return Map.of("status", "cleared");
    }
}
