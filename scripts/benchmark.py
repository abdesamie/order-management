#!/usr/bin/env python3

import argparse
import json
import statistics
import time
import urllib.request


def request(method, url):
    req = urllib.request.Request(url, method=method)
    with urllib.request.urlopen(req, timeout=30) as response:
        body = response.read()
        return json.loads(body) if body else {}


def percentile(values, percentile_value):
    ordered = sorted(values)
    index = round((len(ordered) - 1) * percentile_value)
    return ordered[index]


def run_case(name, url, iterations, clear_url=None, warm_up=False):
    if warm_up:
        request("GET", url)

    durations = []
    queries = []
    cache_statuses = set()
    for _ in range(iterations):
        if clear_url:
            request("DELETE", clear_url)
        started = time.perf_counter()
        payload = request("GET", url)
        durations.append((time.perf_counter() - started) * 1000)
        queries.append(payload["databaseQueries"])
        cache_statuses.add(payload["cacheStatus"])

    return {
        "scenario": name,
        "requests": iterations,
        "client_avg_ms": round(statistics.mean(durations), 3),
        "client_p50_ms": round(percentile(durations, 0.50), 3),
        "client_p95_ms": round(percentile(durations, 0.95), 3),
        "avg_database_queries": round(statistics.mean(queries), 2),
        "cache_status": ",".join(sorted(cache_statuses)),
    }


def main():
    parser = argparse.ArgumentParser(description="Benchmark baseline and optimized API paths")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--iterations", type=int, default=20)
    parser.add_argument("--customer-id", type=int, default=1)
    parser.add_argument("--limit", type=int, default=20)
    args = parser.parse_args()

    query = f"customerId={args.customer_id}&limit={args.limit}"
    baseline = f"{args.base_url}/api/v1/orders/baseline?{query}"
    optimized = f"{args.base_url}/api/v1/orders/optimized?{query}"
    clear_cache = f"{args.base_url}/api/v1/orders/cache"

    health = request("GET", f"{args.base_url}/actuator/health")
    if health.get("status") != "UP":
        raise SystemExit("Application health check is not UP")

    results = [
        run_case("baseline", baseline, args.iterations),
        run_case("optimized-cold-cache", optimized, args.iterations, clear_url=clear_cache),
        run_case("optimized-warm-cache", optimized, args.iterations, warm_up=True),
    ]
    print(json.dumps(results, indent=2))


if __name__ == "__main__":
    main()
