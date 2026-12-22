# Search benchmark • 22 December 2026

The generated TXT workload is independent of the desktop demo. On 5,000 files the full-scan p50 was 53.960 ms and indexed lookup with the result cache bypassed was 3.663 ms. A warm lookup including canonical output took 0.038 ms at p50. Broad queries can still be costly to rank. These measurements exclude the UI.

## Linux engine results

Each pair is **p50 / p95 in milliseconds**, rounded to three decimals. Each cell uses 80 timed samples, equally split across four queries.

| Operation | 1,000 files | 5,000 files |
| --- | ---: | ---: |
| SCAN · walk, read and tokenize | 10.368 / 15.859 | 53.960 / 74.571 |
| INDEXED · SQLite, bypass LRU | 1.455 / 5.492 | 3.663 / 13.531 |
| FIRST · cleared application cache | 1.280 / 4.414 | 1.968 / 12.410 |
| WARM · primed application cache | 0.033 / 0.245 | 0.038 / 0.699 |
| RANK · isolated scoring and sort | 0.182 / 3.822 | 0.108 / 16.069 |

| Files | Generation ms | Initial index ms | Files/s | Main bytes | WAL bytes | SHM bytes | Total bytes |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1,000 | 81.366 | 670.444 | 1,491.55 | 393,216 | 0 | 32,768 | 425,984 |
| 5,000 | 187.737 | 1,340.517 | 3,729.90 | 1,818,624 | 0 | 32,768 | 1,851,392 |

Sizes use logical file lengths after search, with absent sidecars counted as zero. They exclude source files and temporary peak use. Each creation and initial index time is one observation per size. Indexing covers the first synchronous SqliteIndexStore refresh against a new database, including initialization. Throughput divides successfully indexed files by elapsed seconds.

### Why look at individual queries?

5,000 files, 20 timed repetitions per cell. Times below use the same p50 / p95 convention.

| Query | Matches | Scan | Indexed | First | Warm | Ranking alone |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| item17 | 1 | 52.041 / 65.913 | 1.182 / 1.830 | 0.906 / 1.558 | 0.027 / 0.065 | 0.031 / 0.049 |
| graph | 5,000 | 60.007 / 74.571 | 12.103 / 14.710 | 10.513 / 18.663 | 0.395 / 0.932 | 8.707 / 19.843 |
| binary search | 250 | 53.960 / 74.300 | 4.688 / 7.438 | 4.073 / 7.521 | 0.041 / 0.183 | 0.789 / 1.462 |
| neverpresent | 0 | 51.477 / 70.012 | 1.153 / 2.300 | 0.733 / 0.964 | 0.027 / 0.059 | 0.034 / 0.069 |

The graph query illustrates the cost of preserving every hit. Its isolated ranking p95 exceeded indexed retrieval p95. Even FIRST had a worse tail than INDEXED for that query. A lower pooled FIRST median does not establish that a miss improves SQLite speed. Both do a database read. The pooled median lies at a boundary between cheap and expensive queries and can shift with scheduling, JIT and allocation. Never sum independent percentiles to estimate end-to-end time.

## Protocol and audit files

- Linux x86_64, Debian 13, Intel Xeon Platinum 8573C reported by the environment, 9 processors visible to OpenJDK 21.0.13.1, 512 MiB Java heap limit. Virtualized execution, shared resource contention possible. This series ran only on Linux. The separate Mac dataset is audited below. No Windows timing was supplied.
- SearchBenchmark lives under src/test/java/dev/seekos/benchmark. It creates a temporary input directory and separate SQLite file. The seed is 62026. Each UTF-8 file contains three lines with graph, résumé, a unique item, a seeded group and a binary or linear algorithm followed by search or tree practice. Binary occurs every fourth file and search every fifth, giving 50 and 250 AND matches on separate lines. Files are removed in a finally block. No desktop profile or user corpus is used.
- Each size uses a fresh JVM. Within a size all modes share one process and WorkspaceIndex. JVM startup, generation and indexing are outside timed searches. Three complete warm-up rounds precede 20 measured rounds. Query and mode order rotate. The harness parses each query once before comparing modes. It timestamps with System.nanoTime. Percentiles sort samples and use one-based ceil(p × n), so positions 40 and 76 for n = 80.
- SCAN uses FolderScanner, strict file reading and Tokenizer.firstLines for every query. INDEXED bypasses result caching. FIRST clears before the timer. WARM clears and primes before the timer. All four include construction of sorted relative-path and first-line rows. The first matching keyword line is used for each matching file. RANK gets eligible hits beforehand, times just Relevance construction and full ordering, then canonicalizes outside that timer.
- Every warm-up and measured comparison requires equal canonical matches across all modes. The run fails on any mismatch or an unexpected cache hit/miss delta. All 800 recorded rows passed. The summary values were independently recomputed from the raw nanoseconds. The OS page cache was uncontrolled and likely warm. A cleared result cache does not simulate a reboot. The experiment covers small generated text files. No GUI, PDF, AST, startup, I/O contention or personal-laptop claim follows from it.
- [1k raw](benchmarks/1000-samples.csv) · [1k summary](benchmarks/1000-summary.csv) · [1k environment](benchmarks/1000-run.txt)
- [5k raw](benchmarks/5000-samples.csv) · [5k summary](benchmarks/5000-summary.csv) · [5k environment](benchmarks/5000-run.txt)

## Reproduce from the SeekOS root

Use Java 21. The normal build executes a small parity test only. The existing tools/benchmark.py indexing experiment is unchanged. The following commands run both workloads. For the optional unmeasured 10,000-file workload pass 10000 in the loop. Use a new output directory for each run.

### macOS or Linux

```sh
sh ./mvnw clean verify && (
  set -e
  out="$(mktemp -d)"
  echo "$out"
  for n in 1000 5000; do
    java -Xmx512m -cp target/test-classes:target/seekos.jar dev.seekos.benchmark.SearchBenchmark "$n" "$out"
  done
)
```

### Windows PowerShell

```powershell
.\mvnw.cmd clean verify
if ($LASTEXITCODE -ne 0) { throw "Build failed" }
$out = Join-Path $env:TEMP ([guid]::NewGuid().ToString())
Write-Output $out
foreach ($n in 1000,5000) {
    java -Xmx512m -cp "target\test-classes;target\seekos.jar" dev.seekos.benchmark.SearchBenchmark $n $out
    if ($LASTEXITCODE -ne 0) { throw "Benchmark failed" }
}
```

## Apple Silicon · independent audit of the submitted engine run

The developer supplied six Phase 6 benchmark files from a MacBook Air M1. The run records identify Mac OS X aarch64, Eclipse Adoptium 21.0.13.1, 8 processors and a 512 MiB heap limit. The M1 model is developer-reported. Only the six benchmark files were retained. Finder metadata was excluded. These are developer measurements of the Phase 6 engine. The packaged application was not timed.

| Mode | 1,000 files · p50 / p95 ms | 5,000 files · p50 / p95 ms |
| --- | ---: | ---: |
| SCAN | 25.848333 / 28.968083 | 135.078333 / 161.109042 |
| INDEXED | 0.917417 / 2.388625 | 2.458250 / 7.011375 |
| FIRST | 0.671125 / 2.155375 | 2.220458 / 6.948250 |
| WARM | 0.011833 / 0.073166 | 0.015084 / 0.117459 |
| RANK alone | 0.037250 / 1.598042 | 0.066583 / 6.462417 |

| Files | Generation ms | Initial index ms | Files/s | DB + WAL + SHM bytes | Total bytes |
| ---: | ---: | ---: | ---: | --- | ---: |
| 1,000 | 117.990 | 393.968 | 2,538.28 | 393216 + 0 + 32768 | 425984 |
| 5,000 | 471.452 | 795.263 | 6,287.23 | 1740800 + 0 + 32768 | 1773568 |

Run `python3 tools/verify_benchmarks.py` from the root. The audit matched the SearchBenchmark source against the supplied data. Both sizes have the expected seed, 20 unique measured rounds, four queries, five modes and 80 samples per mode. Counts were one rare hit, all files for graph, one in twenty for the AND query and zero for neverpresent. The audit recomputed nearest-rank p50 and p95 from nanoseconds at positions 40 and 76. All 20 Mac percentile values agreed, as did byte totals and rounded throughput. Both original Linux series passed the same checks. The CSV contains counts and durations. File and line equality checks happen inside the original harness and cannot be replayed from aggregate counts alone.

[Mac 1k raw](benchmarks/macos-arm64/1000-samples.csv) · [summary](benchmarks/macos-arm64/1000-summary.csv) · [environment](benchmarks/macos-arm64/1000-run.txt)

[Mac 5k raw](benchmarks/macos-arm64/5000-samples.csv) · [summary](benchmarks/macos-arm64/5000-summary.csv) · [environment](benchmarks/macos-arm64/5000-run.txt)
