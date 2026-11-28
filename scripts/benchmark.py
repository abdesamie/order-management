#!/usr/bin/env python3

"""Sequential baseline benchmark using only the Python standard library."""

import argparse
import json
import statistics
import time
import urllib.request


def request(url):
    with urllib.request.urlopen(url, timeout=30) as response:
        body = response.read()
        return json.loads(body) if body else {}


def percentile(values, percentile_value):
    ordered = sorted(values)
    index = round((len(ordered) - 1) * percentile_value)
    return ordered[index]


def main():
    parser = argparse.ArgumentParser(description="Benchmark the baseline endpoint")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--iterations", type=int, default=20)
    parser.add_argument("--customer-id", type=int, default=1)
    parser.add_argument("--limit", type=int, default=20)
    args = parser.parse_args()

    query = f"customerId={args.customer_id}&limit={args.limit}"
    baseline = f"{args.base_url}/api/v1/orders/baseline?{query}"

    health = request(f"{args.base_url}/actuator/health")
    if health.get("status") != "UP":
        raise SystemExit("Application health check is not UP")

    durations = []
    queries = []
    for _ in range(args.iterations):
        started = time.perf_counter()
        payload = request(baseline)
        durations.append((time.perf_counter() - started) * 1000)
        queries.append(payload["databaseQueries"])

    print(json.dumps({
        "scenario": "baseline",
        "requests": args.iterations,
        "client_avg_ms": round(statistics.mean(durations), 3),
        "client_p50_ms": round(percentile(durations, 0.50), 3),
        "client_p95_ms": round(percentile(durations, 0.95), 3),
        "avg_database_queries": round(statistics.mean(queries), 2),
    }, indent=2))


if __name__ == "__main__":
    main()
