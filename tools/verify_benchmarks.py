"""Audit the two committed Phase 6 datasets without importing personal metadata."""
import csv
from math import ceil
from pathlib import Path

DATA = Path(__file__).resolve().parents[1] / "docs/benchmarks"
MODES = ["SCAN", "INDEXED", "FIRST", "WARM", "RANK"]


def require(valid, message):
    if not valid:
        raise ValueError(message)


def rows(path, header):
    with path.open(encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        require(reader.fieldnames == header.split(), "Unexpected CSV columns")
        data = list(reader)
        require(all(None not in row and None not in row.values() for row in data), "Malformed CSV")
        return data


def audit(folder, size, os_name, java, cpus):
    raw = rows(folder / f"{size}-samples.csv", "files round query mode matches nanoseconds")
    summary = rows(folder / f"{size}-summary.csv", "files mode samples p50_ms p95_ms")
    expected = {"graph": size, "binary search": size // 20, "item17": 1, "neverpresent": 0}
    seen = set()
    times = {mode: [] for mode in MODES}
    for line in raw:
        n, rnd, query, mode, count, ns = line.values()
        key = (rnd, query, mode)
        require(n == str(size) and 1 <= int(rnd) <= 20 and rnd == str(int(rnd)), "Size or round mismatch")
        require(key not in seen and int(count) == expected[query] and int(ns) > 0, "Count, sample or time mismatch")
        seen.add(key)
        times[mode].append(int(ns))
    require(len(raw) == 400 and [r["mode"] for r in summary] == MODES, "Missing trials or modes")
    for r in summary:
        values = sorted(times[r["mode"]])
        require(len(values) == 80 and r["files"] == str(size) and r["samples"] == "80", "Sample mismatch")
        for percent in (50, 95):
            ns = values[ceil(percent * len(values) / 100) - 1]
            require(f"{ns / 1e6:.6f}" == r[f"p{percent}_ms"], "Percentile mismatch")
    lines = (folder / f"{size}-run.txt").read_text(encoding="utf-8").splitlines()
    meta = dict(line.split("=", 1) for line in lines)
    keys = "files seed generation_ms index_ms files_per_second db_bytes wal_bytes shm_bytes total_bytes os java processors max_heap_bytes"
    require(list(meta) == keys.split() and len(meta) == len(lines), "Unexpected run metadata")
    require(meta["os"] == os_name and meta["java"] == java and int(meta["processors"]) == cpus, "Platform mismatch")
    require(meta["seed"] == "62026" and int(meta["files"]) == size and int(meta["max_heap_bytes"]) == 512 * 2**20,
            "Workload mismatch")
    bytes_used = [int(meta[k + "_bytes"]) for k in ("db", "wal", "shm")]
    require(sum(bytes_used) == int(meta["total_bytes"]) and min(bytes_used) >= 0 and bytes_used[0] > 0, "Storage mismatch")
    # Published durations are rounded to 0.001 ms and throughputs to 0.01 files/s.
    duration = float(meta["index_ms"])
    rate = float(meta["files_per_second"])
    require(float(meta["generation_ms"]) > 0 and duration > 0 and
            size * 1000 / (duration + .0005) - .005 <= rate <= size * 1000 / (duration - .0005) + .005,
            "Throughput inconsistent with rounded duration")
    print(f"PASS {os_name} / {size} files / 400 rows / all match counts, percentiles and metadata")


if __name__ == "__main__":
    for files in (1000, 5000):
        audit(DATA, files, "Linux amd64", "Debian 21.0.13.1", 9)
        audit(DATA / "macos-arm64", files, "Mac OS X aarch64", "Eclipse Adoptium 21.0.13.1", 8)
