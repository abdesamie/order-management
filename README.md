# Order Management Service

A Spring Boot order-management service with a single baseline endpoint. This repository is the **starting state** for the investigation: `OrderQueryRepository.findBaseline` deliberately uses an N+1 query pattern. The in-place DTO-projection fix will be applied during the recorded workflow.

## What This Demonstrates

- Detecting an N+1 query pattern in a Spring JDBC repository
- Measuring query counts from the API response with `curl`
- Measuring concurrency and p99 latency with the supplied JMeter plan
- Identifying the hot method with VisualVM
- Rewriting the existing method in place without adding another endpoint or a cache

## Request Flow

```mermaid
flowchart LR
    C[Client] --> B[GET /api/v1/orders/baseline]
    B --> S[OrderPerformanceService]
    S --> R[OrderQueryRepository.findBaseline]
    R --> DB[(H2 database)]
```

There is only one endpoint. No cache and no second endpoint are present.

## Current Behavior

| Method | Database behavior | Queries for 20 orders |
|---|---|---:|
| `findBaseline` | Full order scan, then customer, item, and product lookups per order | 121 |

The response reports `databaseQueries` and `durationMs`, so query count is the primary signal and p99 latency is the user-visible confirmation.

## Run Locally

Requirements: Java 17 or newer. H2 is used by default, so Docker is not required.

```bash
./mvnw spring-boot:run
```

The application creates deterministic demo data containing 100 customers, 1,000 products, 5,000 orders, and approximately 25,000 order items.

Call the only endpoint with `curl`:

```bash
curl 'http://localhost:8080/api/v1/orders/baseline?customerId=1&limit=20'
```

Each response reports:

```json
{
  "customerId": 1,
  "limit": 20,
  "databaseQueries": 121,
  "durationMs": 226.0,
  "orders": []
}
```

## Load Testing with JMeter

Open the supplied `Concurrent Order Requests.jmx` plan in JMeter. It is configured for 500 users, a 0-second ramp-up, and 50 loops against `/api/v1/orders/baseline`.

Before running, enable the response assertion:

- Field: `Assertion.response_code`
- Value: `200`

The assertion is already present but disabled. Do not switch it to `Assertion.response_message`, because a successful HTTP 200 response message is `OK`, not `200`.

Use the built-in **Summary Report** listener so the run shows sample count, errors, average, and p99 latency. Run the plan headless with separate result files:

```bash
jmeter -n -t "Concurrent Order Requests.jmx" -Jusers=500 -Jrampup=0 -Jloops=50 \
  -Jport=8080 -Jpath=/api/v1/orders/baseline -l results-before.jtl
```

After rewriting `findBaseline`, run the same plan again:

```bash
jmeter -n -t "Concurrent Order Requests.jmx" -Jusers=500 -Jrampup=0 -Jloops=50 \
  -Jport=8080 -Jpath=/api/v1/orders/baseline -l results-after.jtl
```

Open both `.jtl` files in JMeter's Summary Report and compare the p99 values. Use `curl` before and after the change to confirm that `databaseQueries` drops from 121 to 1. Attach VisualVM before starting the load run to show the idle application, then keep CPU sampling active during JMeter execution to confirm that samples are dominated by `OrderQueryRepository.findBaseline` and `JdbcTemplate` lookups. The only load generator used in the recorded workflow is JMeter; no Python script is needed.

## Observability

Useful endpoints:

- Health: `GET /actuator/health`
- Metric catalog: `GET /actuator/metrics`
- Custom timer: `GET /actuator/metrics/ordermanagement.order.summary`
- Query counter: `GET /actuator/metrics/ordermanagement.database.queries`
- Prometheus scrape: `GET /actuator/prometheus`

## Verification

Run the tests from IntelliJ (or locally with `./mvnw verify`).

The checked-in tests document the starting implementation:

- Uses 31 database queries for five orders with the reduced test dataset.
- Uses 15 database queries for two orders.
- Returns the requested customer's orders in descending creation time.
- Honors the requested limit.

After the in-place rewrite of `findBaseline`, change both query-count assertions to `1` and re-run the tests. The correctness assertions stay unchanged:

```java
assertThat(response.databaseQueries()).isEqualTo(1);
```

## Production Notes

This service isolates one data-access issue for review. A production implementation should additionally enforce API authentication and authorization, load test with production-like data distribution, inspect query plans on the target database, and set service-level objectives before rollout.

## License

[MIT](LICENSE)
