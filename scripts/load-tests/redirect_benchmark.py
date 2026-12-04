#!/usr/bin/env python3
"""Measure local redirect latency, throughput, and correctness without following redirects."""

import argparse
from array import array
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPConnection, HTTPException, HTTPSConnection
import json
import math
from pathlib import Path
import re
from threading import Barrier
from time import monotonic, perf_counter_ns
from urllib.parse import urlsplit


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:8080")
    parser.add_argument("--code", required=True)
    parser.add_argument("--expected-location", required=True)
    parser.add_argument("--label", required=True)
    parser.add_argument("--workers", type=int, default=20)
    parser.add_argument("--seconds", type=float, default=20)
    parser.add_argument("--timeout", type=float, default=3)
    parser.add_argument("--warmup", type=int, default=5)
    parser.add_argument("--max-error-rate", type=float, default=0)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()

    base = urlsplit(args.base_url)
    if (base.scheme not in {"http", "https"} or base.hostname not in {"127.0.0.1", "localhost", "::1"}
            or base.path not in {"", "/"} or base.query or base.fragment or base.username):
        parser.error("--base-url must be a loopback HTTP(S) origin")
    try:
        port = base.port
    except ValueError as exc:
        parser.error(str(exc))
    if not re.fullmatch(r"[A-Za-z0-9_-]{1,32}", args.code):
        parser.error("--code must be a valid short code")
    if not 1 <= args.workers <= 256 or not 0 <= args.warmup <= 100:
        parser.error("--workers must be 1–256 and --warmup must be 0–100")
    if not 0 < args.seconds <= 600 or not 0 < args.timeout <= 60:
        parser.error("--seconds must be in (0, 600] and --timeout in (0, 60]")
    if not 0 <= args.max_error_rate <= 1:
        parser.error("--max-error-rate must be a fraction from 0 to 1")
    connection_type = HTTPSConnection if base.scheme == "https" else HTTPConnection
    return args, lambda: connection_type(base.hostname, port, timeout=args.timeout)


def redirect(connection, path, expected_location):
    try:
        connection.request("GET", path, headers={"Accept": "*/*"})
        response = connection.getresponse()
        status, location = response.status, response.getheader("Location")
        while response.read(8192):
            pass
    except (OSError, HTTPException) as exc:
        connection.close()
        return None, type(exc).__name__

    if status != 302:
        return status, f"unexpected_status_{status}"
    if location != expected_location:
        return status, "incorrect_location"
    return status, None


def percentile(sorted_values, fraction):
    if sorted_values:
        index = max(0, math.ceil(len(sorted_values) * fraction) - 1)
        return round(sorted_values[index] / 1_000_000, 3)
    return None


def benchmark(args, connect):
    path = "/" + args.code
    warmup_errors = Counter()
    connection = connect()
    try:
        for _ in range(args.warmup):
            _, error = redirect(connection, path, args.expected_location)
            if error:
                warmup_errors[error] += 1
    finally:
        connection.close()
    if warmup_errors:
        return {"scenario": args.label, "warmup_errors": dict(warmup_errors)}, False

    # Start timing after all worker threads have reached the barrier.
    started = []
    barrier = Barrier(args.workers, action=lambda: started.append(monotonic()))

    def worker():
        times = array("Q")
        statuses, errors = Counter(), Counter()
        connection = connect()
        try:
            barrier.wait()
            deadline = started[0] + args.seconds
            while monotonic() < deadline:
                before = perf_counter_ns()
                status, error = redirect(connection, path, args.expected_location)
                if status is not None:
                    statuses[str(status)] += 1
                if error:
                    errors[error] += 1
                else:
                    times.append(perf_counter_ns() - before)
        finally:
            connection.close()
        return times, statuses, errors

    with ThreadPoolExecutor(max_workers=args.workers) as executor:
        futures = [executor.submit(worker) for _ in range(args.workers)]
        samples = [future.result() for future in futures]
    elapsed = monotonic() - started[0]

    statuses, errors = Counter(), Counter()
    for _, worker_statuses, worker_errors in samples:
        statuses.update(worker_statuses)
        errors.update(worker_errors)
    times = sorted(timing for worker_times, _, _ in samples for timing in worker_times)
    error_count = errors.total()
    attempts = len(times) + error_count
    error_rate = error_count / attempts if attempts else 1.0
    passed = bool(times) and error_rate <= args.max_error_rate
    return {
        "scenario": args.label,
        "workers": args.workers,
        "requested_seconds": args.seconds,
        "elapsed_seconds": round(elapsed, 3),
        "attempts": attempts,
        "successful_redirects": len(times),
        "requests_per_second": round(attempts / elapsed, 2),
        "successful_redirects_per_second": round(len(times) / elapsed, 2),
        "error_rate_percent": round(error_rate * 100, 3),
        "successful_latency_ms": {
            "p50": percentile(times, 0.50),
            "p95": percentile(times, 0.95),
            "p99": percentile(times, 0.99),
        },
        "statuses": dict(statuses),
        "errors": dict(errors),
        "passed": passed,
    }, passed


def main():
    args, connect = parse_args()
    report, passed = benchmark(args, connect)
    rendered = json.dumps(report, indent=2)
    print(rendered)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(rendered + "\n", encoding="utf-8")
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
