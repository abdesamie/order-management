# Order Management Service

A Spring Boot order-management service that compares an intentionally inefficient order-summary implementation with an optimized SQL and caching strategy.

The two endpoints return the same business result. The difference is how much work they ask the database to perform.

## What This Demonstrates

- Detecting full-table reads and N+1 query patterns
- Replacing application-side aggregation with one set-based SQL query
- Designing an index around filter and sort access patterns
- Adding Caffeine caching with explicit hit and miss behavior
- Publishing application, HTTP, cache, and custom metrics with Actuator and Prometheus
- Validating correctness before comparing performance

## Request Flow

```mermaid
flowchart LR
    C[Client] --> B[Baseline endpoint]
    C --> O[Optimized endpoint]
    B --> F[Full order scan]
    F --> N[Customer, item, and product queries per order]
    O --> K{Caffeine cache}
    K -->|Miss| Q[Single aggregate SQL query]
    K -->|Hit| R[Cached result]
    N --> DB[(Database)]
    Q --> DB
```

## Strategies

| Strategy | Database behavior | Expected query count for 20 orders |
|---|---|---:|
| Baseline | Full order scan, then customer, items, and product lookups | 100+ |
| Optimized, cold cache | Indexed filter plus joins and aggregation | 1 |
| Optimized, warm cache | Caffeine lookup | 0 |

Query counts are included in every API response and asserted by integration tests. Latency varies by machine, so this repository includes a benchmark command instead of presenting unrepeatable numbers.

## Measured Snapshot

Local development run on Apple Silicon with Java 17, H2, 5,000 orders, 20 returned orders, and 100 sequential requests per scenario:

| Scenario | Client average | P50 | P95 | Average database queries |
|---|---:|---:|---:|---:|
| Baseline | 6.042 ms | 5.336 ms | 9.386 ms | 121 |
| Optimized, cold cache | 2.845 ms | 2.845 ms | 4.029 ms | 1 |
| Optimized, warm cache | 1.803 ms | 1.718 ms | 3.027 ms | 0 |

These numbers are a reproducible local snapshot, not a production capacity claim. The query-count reduction is the primary result; production validation would require the target database, production-like data distribution, concurrency, and query-plan inspection.

## Run Locally

Requirements: Java 17 or newer. H2 is used by default, so Docker is not required.

```bash
./mvnw spring-boot:run
```

The application creates deterministic demo data containing 100 customers, 1,000 products, 5,000 orders, and approximately 25,000 order items.

Try both implementations:

```bash
curl 'http://localhost:8080/api/v1/orders/baseline?customerId=1&limit=20'
curl 'http://localhost:8080/api/v1/orders/optimized?customerId=1&limit=20'
curl -X DELETE 'http://localhost:8080/api/v1/orders/cache'
```

Each response reports:

```json
{
  "strategy": "optimized",
  "customerId": 1,
  "limit": 20,
  "databaseQueries": 1,
  "durationMs": 12.34,
  "cacheStatus": "MISS",
  "orders": []
}
```

## Run the Benchmark

Start the application, then run:

```bash
python3 scripts/benchmark.py --iterations 20
```

The benchmark measures baseline, optimized with a cold cache, and optimized with a warm cache. It reports client-side average, P50, P95, average database queries, and cache status.

## Concurrent Load Without JMeter

If you do not want to install and configure JMeter, use the stdlib-only load generator. Each worker keeps one HTTP/1.1 connection alive across its loop (JMeter `use_keepalive=true`), so latency reflects the application rather than Python connection setup. It reports p50/p95/**p99**, an **error/timeout count**, and the `databaseQueries` value returned by the API.

Defaults mirror the supplied JMeter plan (`users=50`, `rampup=10`, `loops=20`, `response_timeout=30`):

```bash
python3 scripts/concurrent_benchmark.py --base-url http://localhost:8081
```

With a 10-second ramp, H2 absorbs the load and the p99 gap is small. To expose the N+1 penalty on H2, remove the ramp so all 50 workers fire together:

```bash
python3 scripts/concurrent_benchmark.py \
  --base-url http://localhost:8081 \
  --users 50 --iterations 5 --rampup 0 --timeout 5
```

Observed on H2 with that burst: baseline **p99 ≈ 226 ms at 121 queries**, optimized warm **p99 ≈ 38 ms at 0 queries**. Timed-out requests are counted as `ERROR` and included in p99 as `timeout × 1000` ms, so a true stall is visible instead of being hidden.

It prints three scenarios:

| Scenario | Meaning |
|---|---|
| `baseline-concurrent` | N+1 implementation under concurrent load |
| `optimized-cold` | DTO projection with the cache cleared before every request (1 query) |
| `optimized-concurrent-warm` | Same concurrent load after the cache is warm (0 queries) |

Use p99, `errors`, and `avg_database_queries` for the before/after comparison. The JDK Flight Recorder / VisualVM profiler can be attached to the same process while this script runs to confirm that the baseline thread samples are dominated by `OrderQueryRepository.findBaseline` and `JdbcTemplate` lookups.

## Run with MySQL

```bash
docker compose up -d mysql
SPRING_PROFILES_ACTIVE=mysql ./mvnw spring-boot:run
```

Environment variables `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` can override the defaults in `application-mysql.yml`.

## Observability

Useful endpoints:

- Health: `GET /actuator/health`
- Metric catalog: `GET /actuator/metrics`
- Custom timer: `GET /actuator/metrics/ordermanagement.order.summary`
- Query counter: `GET /actuator/metrics/ordermanagement.database.queries`
- Prometheus scrape: `GET /actuator/prometheus`

The custom timer is tagged by strategy and cache status. Spring Boot also exports HTTP server, HikariCP, JVM, process, and Caffeine cache metrics.

## Verification

```bash
./mvnw verify
```

The tests prove that:

- Baseline and optimized implementations return identical order summaries.
- The optimized cold-cache path executes one database query.
- A repeated optimized request is served from cache with zero database queries.

## Production Notes

This repository isolates performance techniques for learning and review. A production implementation should additionally define cache invalidation from write events, enforce API authentication and authorization, load test with production-like data distribution, inspect query plans on the target database, and set service-level objectives before rollout.

## License

[MIT](LICENSE)
