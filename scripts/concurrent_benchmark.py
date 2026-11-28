#!/usr/bin/env python3

"""JMeter-equivalent load generator for the order-management service.

Uses only the Python standard library. Each worker keeps one HTTP/1.1
connection alive across its loop (like JMeter's use_keepalive=true), so the
measured latency reflects the application instead of Python connection setup.

It mirrors the supplied JMeter plan:
  users    = ThreadGroup.num_threads
  rampup   = ThreadGroup.ramp_time (seconds)
  iterations = LoopController.loops
  timeout  = HTTPSampler.response_timeout (seconds)

Timed-out requests are reported as ERROR and counted as `timeout * 1000` ms in
the percentiles, so a stall is visible instead of silently disappearing.
"""

import argparse
import http.client
import json
import math
import statistics
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urlparse


def percentile(values, q):
    if not values:
        return 0.0
    ordered = sorted(values)
    index = max(0, math.ceil(q * len(ordered)) - 1)
    return ordered[min(index, len(ordered) - 1)]


def summarize(records):
    durations = [record[0] for record in records]
    queries = [record[1] for record in records]
    statuses = sorted({record[2] for record in records})
    errors = sum(1 for record in records if record[2] == "ERROR")
    return {
        "requests": len(records),
        "errors": errors,
        "client_avg_ms": round(statistics.mean(durations), 3),
        "client_p50_ms": round(percentile(durations, 0.50), 3),
        "client_p95_ms": round(percentile(durations, 0.95), 3),
        "client_p99_ms": round(percentile(durations, 0.99), 3),
        "avg_database_queries": round(statistics.mean(queries), 2),
        "cache_status": ",".join(statuses),
    }


def open_connection(parsed, timeout):
    return http.client.HTTPConnection(parsed.hostname, parsed.port or 80,
                                      timeout=timeout)


def exchange(conn, method, path, timeout):
    """One HTTP exchange on a reusable connection."""
    conn.request(method, path, headers={"Accept": "application/json"})
    response = conn.getresponse()
    body = response.read()
    payload = json.loads(body) if body else {}
    return response.status, payload


def request_once(parsed, method, path, timeout):
    conn = open_connection(parsed, timeout)
    try:
        return exchange(conn, method, path, timeout)
    finally:
        conn.close()


def run_case(name, parsed, endpoint, query, clear_path, users, iterations,
             timeout, rampup=0, warm_up=False, clear_each=False):
    get_path = f"{endpoint}?{query}"

    if warm_up:
        request_once(parsed, "GET", get_path, timeout)

    records = []
    lock = threading.Lock()

    def worker(index):
        if rampup:
            time.sleep(index * rampup / users)

        conn = open_connection(parsed, timeout)
        local = []
        try:
            for _ in range(iterations):
                if clear_each:
                    try:
                        exchange(conn, "DELETE", clear_path, timeout)
                    except Exception:
                        conn.close()
                        conn = open_connection(parsed, timeout)

                started = time.perf_counter()
                try:
                    _, payload = exchange(conn, "GET", get_path, timeout)
                    elapsed_ms = (time.perf_counter() - started) * 1000
                    local.append((
                        elapsed_ms,
                        payload["databaseQueries"],
                        payload.get("cacheStatus", "NOT_APPLICABLE"),
                    ))
                except Exception:
                    local.append((timeout * 1000, 0, "ERROR"))
                    conn.close()
                    conn = open_connection(parsed, timeout)
        finally:
            conn.close()

        with lock:
            records.extend(local)

    with ThreadPoolExecutor(max_workers=users) as pool:
        list(pool.map(worker, range(users)))

    return {"scenario": name, "users": users, **summarize(records)}


def main():
    parser = argparse.ArgumentParser(
        description="JMeter-equivalent baseline vs optimized comparison")
    parser.add_argument("--base-url", default="http://localhost:8081")
    parser.add_argument("--users", type=int, default=50,
                        help="ThreadGroup.num_threads")
    parser.add_argument("--rampup", type=int, default=10,
                        help="ThreadGroup.ramp_time in seconds")
    parser.add_argument("--iterations", type=int, default=20,
                        help="LoopController.loops")
    parser.add_argument("--timeout", type=int, default=30,
                        help="HTTPSampler.response_timeout in seconds")
    parser.add_argument("--customer-id", type=int, default=1)
    parser.add_argument("--limit", type=int, default=20)
    args = parser.parse_args()

    if args.users < 1 or args.iterations < 1:
        raise SystemExit("--users and --iterations must be >= 1")

    parsed = urlparse(args.base_url)
    query = f"customerId={args.customer_id}&limit={args.limit}"
    baseline_path = "/api/v1/orders/baseline"
    optimized_path = "/api/v1/orders/optimized"
    clear_path = "/api/v1/orders/cache"

    try:
        status, health = request_once(parsed, "GET", "/actuator/health", args.timeout)
    except Exception as exc:
        raise SystemExit(f"Cannot reach {args.base_url}: {exc}")
    if status != 200 or health.get("status") != "UP":
        raise SystemExit(f"Application health check is not UP: {health}")

    results = [
        run_case("baseline-concurrent", parsed, baseline_path, query, clear_path,
                 args.users, args.iterations, args.timeout, args.rampup),
        # run_case("optimized-cold", parsed, optimized_path, query, clear_path,
        #          1, args.iterations, args.timeout, clear_each=True),
        # run_case("optimized-concurrent-warm", parsed, optimized_path, query, clear_path,
        #          args.users, args.iterations, args.timeout, args.rampup,
        #          warm_up=True),
    ]
    print(json.dumps(results, indent=2))


if __name__ == "__main__":
    main()
