# Order Management Service

A Spring Boot service with a single order-summary endpoint. The endpoint starts with a deliberate N+1 query implementation; the investigation rewrites that same method in place with a single-query DTO projection.

## What This Demonstrates

- Detecting an N+1 query pattern in a Spring JDBC repository
- Replacing application-side aggregation with one set-based SQL query
- Keeping the API contract unchanged while changing the data-access method
- Measuring query counts from the API response and p99 latency under concurrent load
- Verifying correctness with Spring Boot integration tests

## Request Flow

```mermaid
flowchart LR
    C[Client] --> B[GET /api/v1/orders/baseline]
    B --> S[OrderPerformanceService]
    S --> R[OrderQueryRepository.findBaseline]
    R --> DB[(H2 database)]
```

There is only one endpoint. No cache and no separate "optimized" endpoint are present.

## Strategies

| Version of `findBaseline` | Database behavior | Queries for 20 orders |
|---|---|---:|
| Before fix | Full order scan, then customer, item, and product lookups | 121 |
| After fix | One joined, aggregated SQL query mapped to DTOs | 1 |

The response reports `databaseQueries` and `durationMs` so query count is the primary signal and p99 latency is the user-visible confirmation.

## Measured Snapshot

Local development run on Apple Silicon with Java 17, H2, 5,000 orders, 20 returned orders, and 50 concurrent workers with a zero-second ramp:

| Version | Requests | Errors | p99 | Average database queries |
|---|---:|---:|---:|---:|
| Before fix (N+1) | 250 | 0 | 225.982 ms | 121 |
| After fix (DTO projection) | 250 | 0 | 45.098 ms | 1 |

These numbers are a reproducible local snapshot, not a production capacity claim. The query-count reduction is the primary result; production validation would require the target database, production-like data distribution, concurrency, and query-plan inspection.

## Run Locally

Requirements: Java 17 or newer. H2 is used by default, so Docker is not required.

```bash
./mvnw spring-boot:run
```

The application creates deterministic demo data containing 100 customers, 1,000 products, 5,000 orders, and approximately 25,000 order items.

Call the only endpoint:

```bash
curl 'http://localhost:8080/api/v1/orders/baseline?customerId=1&limit=20'
```

Each response reports:

```json
{
  "customerId": 1,
  "limit": 20,
  "databaseQueries": 1,
  "durationMs": 12.34,
  "orders": []
}
```

`databaseQueries` is 121 before the in-place fix and 1 after it.

## Run the Benchmarks

Sequential smoke benchmark:

```bash
python3 scripts/benchmark.py
```

Concurrent benchmark mirroring the supplied JMeter plan (`users=50`, `rampup=10`, `iterations=20`, `response_timeout=30`):

```bash
python3 scripts/concurrent_benchmark.py --base-url http://localhost:8080
```

With a 10-second ramp, H2 absorbs the load. To expose the N+1 penalty, remove the ramp so all 50 workers fire together:

```bash
python3 scripts/concurrent_benchmark.py \
  --base-url http://localhost:8080 \
  --users 50 --iterations 5 --rampup 0 --timeout 5
```

Run the same command before and after rewriting `findBaseline`. The script reports p50/p95/**p99**, an **error/timeout count**, and the `databaseQueries` value returned by the API. Timed-out requests are counted as `ERROR` and included in p99 as `timeout × 1000` ms, so a true stall is visible instead of being hidden. VisualVM can be attached to the same process while this script runs to confirm that pre-fix samples are dominated by `OrderQueryRepository.findBaseline` and `JdbcTemplate` lookups.

## Observability

Useful endpoints:

- Health: `GET /actuator/health`
- Metric catalog: `GET /actuator/metrics`
- Custom timer: `GET /actuator/metrics/ordermanagement.order.summary`
- Query counter: `GET /actuator/metrics/ordermanagement.database.queries`
- Prometheus scrape: `GET /actuator/prometheus`

## Verification

```bash
./mvnw verify
```

The tests prove that:

- `findBaseline` executes exactly one database query after the in-place fix.
- The endpoint returns the requested customer's orders in descending creation time.
- The endpoint honors the requested limit.

## Production Notes

This service isolates one data-access technique for review. A production implementation should additionally enforce API authentication and authorization, load test with production-like data distribution, inspect query plans on the target database, and set service-level objectives before rollout.

## License

[MIT](LICENSE)
