# Phase 4 validation · 20 December 2026

## Build evidence

Debian GNU/Linux 13, x86_64, Debian OpenJDK 21.0.13.1 and Maven 3.9.11 through the wrapper. Dependencies used a local Maven cache and temporary network settings outside the release. No Mac, Windows or remote CI execution was observed. These are functional checks. There is no performance claim.

The uploaded Phase 3 archive passed 46 Surefire and 4 Failsafe tests before editing. The new code passed the following complete build.

```console
$ sh ./mvnw clean verify
[INFO] Tests run: 70, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

| New suite | Count | Main checks |
| --- | ---: | --- |
| JavaAnalyzerTest | 4 | Java 21 patterns, declaration kinds, calls, qualified names, generics, empty partial results |
| SearchQueryTest | 3 | Unicode names, whole words, repeated filters, import wildcards, invalid syntax |
| CodeSearchTest | 7 | AND evidence, fallback, updates, duplicate guards, parallel roots, v1 upgrade, forced DDL and publication rollback |
| PdfSearchTest | 10 | Real generated PDFs, blank pages, excerpts, case, cleanup, image-only, encrypted and corrupt files, limits, automatic updates for both formats |
| Phase4JarIT | 2 | Distinct JVMs running the shaded JAR with sources moved, CLI help and error exits |

The previous 50 tests remain unchanged. The 26 additions bring the total to 76. Tests use temporary directories and synthetic data. Watch tests poll conditions against a deadline.

## Reproduce the CLI checks

From the built checkout, use fresh demo databases. A previous index changes the counts.

```sh
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
java -jar target/seekos.jar search "deadlock" --db .local-data/demo.sqlite
java -jar target/seekos.jar index demo --db .local-data/p4.sqlite
for q in "uses:HashMap" "calls:getOrDefault" "getOrDefault" "method:getOrDefault" "class:Student" "method:binarySearch" "uses:HashMap calls:getOrDefault" "type:java uses:PriorityQueue" "imports:java.util.HashMap" "deadlock type:pdf" "deadlock binary type:pdf" "binary search" "type:pdf"
do
  echo "> $q"
  java -jar target/seekos.jar search "$q" --db .local-data/p4.sqlite
done
java -jar target/seekos.jar index demo --db .local-data/p4.sqlite
```

Original examples still return `Algorithms.txt:1` and `OS.txt:1`. The following is the demo output. The first PDFBox run can also log local font-cache information on stderr.

```text
New 5 | Changed 0 | Skipped 0 | Unchanged 0 | Deleted 0 | folder-1
> uses:HashMap
Matches 1
Student.java:6 | uses:HashMap@6
> calls:getOrDefault
Matches 1
Student.java:14 | calls:getOrDefault@14
> getOrDefault
Matches 2
NotesOnly.java:3
Student.java:14
> method:getOrDefault
Matches 1
NotesOnly.java:4 | method:getOrDefault@4
> class:Student
Matches 1
Student.java:5 | class:Student@5
> method:binarySearch
Matches 1
Student.java:17 | method:binarySearch@17
> uses:HashMap calls:getOrDefault
Matches 1
Student.java:6 | uses:HashMap@6 | calls:getOrDefault@14
> type:java uses:PriorityQueue
Matches 1
Student.java:7 | uses:PriorityQueue@7
> imports:java.util.HashMap
Matches 1
Student.java:2 | imports:java.util.HashMap@2
> deadlock type:pdf
Matches 2
File: CS-Notes.pdf
Page: 1
Preview: …/ REVISION CARDS 01 / 04 Operating Systems Deadlock occurs when two or more processes wait indefinitely for resources held by each other. Example: process A ho…
File: CS-Notes.pdf
Page: 4
Preview: …/ 04 Lock Ordering A lock order can prevent deadlock. If every worker requests resources in the same order, circular wait cannot form. Ask both workers to acqui…
> deadlock binary type:pdf
Matches 0
> binary search
Matches 2
File: CS-Notes.pdf
Page: 2
Preview: SEEKOS / REVISION CARDS 02 / 04 Binary Search Binary search compares a target with the middle value of a sorted range. Each comparison eliminates about half the…
Revision.md:2
> type:pdf
Matches 1
CS-Notes.pdf
New 0 | Changed 0 | Skipped 0 | Unchanged 5 | Deleted 0 | folder-1
```

## Migration, recovery and live processes

- A copy of a database created by the original P3 JAR could answer `getOrDefault` at `Frequency.java:7` before migration. A structured query requested an upgrade. Refreshing unchanged `examples` using P4 reported `New 0 | Changed 1 | Skipped 0 | Unchanged 2 | Deleted 0 | folder-1`. The query `uses:HashMap` then returned `Frequency.java:5 | uses:HashMap@5`. A second pass reported all three unchanged.
- On Linux a disposable indexed PDF had its read permission removed. The next refresh reported one skipped input and retained the two existing page hits. Restoring access produced one unchanged input. This behavior can show stale data until the next successful read.
- A separate watch JVM ran on a temporary folder. Search JVMs read the same SQLite database after each committed change. See [the exact Mac commands](INTEGRATION.md). After Ctrl+C via SIGINT, both the watcher and the restart printed STOPPING and STOPPED and returned signal status 130. SQLite reported `integrity_check = ok`, no foreign-key violations and zero remaining files.

| Action | Query | Observed result |
| --- | --- | --- |
| Create Graph.java and Revision.pdf | `uses:PriorityQueue` | `Graph.java:1 \| uses:PriorityQueue@1` |
| Same batch | `deadlock type:pdf` | Revision.pdf, pages 1 and 4 |
| Edit Java and rename PDF | `uses:HashMap` | `Graph.java:1 \| uses:HashMap@1` |
| Same batch | `uses:PriorityQueue` | Matches 0 |
| Same batch | `deadlock type:pdf` | OS.pdf, pages 1 and 4 |
| Delete both and restart | `uses:HashMap` and `deadlock type:pdf` | Matches 0 before and after restart |

## Prior release record

The archived P3 commands, counts and benchmark below describe the P3 binary. Use the P4 commands above for the current build.

## Phase 3 verification and Mac demo

## What was run

On 19 December 2026 the Linux x86_64 environment used Debian OpenJDK 21.0.13.1, Maven 3.9.11 through the preserved wrapper, JUnit 5 and SQLite JDBC 3.51.1.0. The build used cached Maven artifacts. SQLite and the application ran locally. JDK 21 must be installed. The first build on a fresh machine may need internet access for Maven.

The unchanged P2 build passed 25 tests. The following is abbreviated output from the P3 build.

```console
$ sh ./mvnw clean verify
[INFO] Tests run: 46, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

| Suite | Passed | Main evidence |
| --- | ---: | --- |
| SearchTest | 6 | P1 match and traversal semantics |
| SeekOsCliTest | 2 | Original outputs and arguments |
| SqliteIndexStoreTest | 14 | P2 persistence, duplicate constraints, forced rollback, missing and unreadable sources |
| SeekOsJarIT | 3 | Native resources and separate JVMs after source movement |
| FilePipelineTest | 3 | Two simultaneous workers via latch, one-slot backpressure, synthetic worker failure and configuration bounds |
| DatabaseWriterTest | 5 | A staged generation discarded, concurrent commit detected, reads during an open write transaction, 1,001-file parity, recreation after delete |
| EventBufferTest | 5 | Coalescing, capacity collapse, overflow recovery signal, periodic scan and failed registration |
| IndexingServiceTest | 10 | Real file events, rename and move, new subtree, edit during startup, restart, periodic repair, excluded paths, Unicode, multiple roots, read failure |
| WatchCommandTest | 1 | CLI validation and help |
| WatchJarIT | 1 | Packaged watcher, separate search, termination and reopening |
| **Total** | **50** | **25 original + 25 new, no failures, errors or skips** |

Independent compatibility check used a synthetic copy of examples. The Phase 2 JAR inserted three files into a new database. The Phase 3 JAR refreshed it and reported three unchanged. Both JARs then found Algorithms.txt at line 1 for binary search. No data migration was needed.

## Reproduce on a MacBook Air M1

Start in the extracted project root. The two terminals share a new temporary demo directory. Each command uses the same JAR and DB. The test file is disposable. Leave the sample files in the project untouched.

**Terminal 1**

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
sh ./mvnw -v
sh ./mvnw clean verify
session="$(mktemp -d)"
mkdir "$session/demo"
cp target/seekos.jar "$session/seekos.jar"
cd "$session"
printf 'cd "%s"\n' "$PWD"
java -jar seekos.jar watch demo --db data/demo.sqlite --threads 4 --queue-size 100 --debounce-ms 400
```

Copy the printed `cd` line into Terminal 2. Keep that temporary path private. Wait until the first WATCHING line appears.

**Terminal 2**

Run each group separately. After each write, wait for the corresponding commit summary in Terminal 1. Depending on the OS, a save may produce several events or wait for periodic reconciliation.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
printf 'import java.util.PriorityQueue;\nclass Graph {}\n' > demo/Graph.java
# Wait for new=1.
java -jar seekos.jar search PriorityQueue --db data/demo.sqlite
```

```sh
printf 'import java.util.HashMap;\nclass Graph {}\n' > demo/Graph.java
# Wait for changed=1.
java -jar seekos.jar search HashMap --db data/demo.sqlite
java -jar seekos.jar search PriorityQueue --db data/demo.sqlite
```

```sh
rm demo/Graph.java
# Wait for deleted=1.
java -jar seekos.jar search HashMap --db data/demo.sqlite
```

In Terminal 1 press Ctrl+C. Wait for STOPPED. Restart in the same temporary folder.

```sh
java -jar seekos.jar watch demo --db data/demo.sqlite --threads 4 --queue-size 100 --debounce-ms 400
```

In Terminal 2, after WATCHING, run the query again. Then press Ctrl+C in Terminal 1.

```sh
java -jar seekos.jar search HashMap --db data/demo.sqlite
```

## Observed execution on Linux

The test harness used a fresh temporary working directory, an absolute path to the built target/seekos.jar, the same watch options and query arguments above, and separate JVMs. It wrote the same Graph.java content, waited for summary markers, unlinked the synthetic file, and sent SIGINT twice. Terminal paths and executable location are the only shell setup differences. The status lines below are from one run. Timings, event counts and thread peaks vary.

**Terminal 1, including restart**

```text
STARTING
INDEXING full
WATCHING folder-1 new=0 changed=0 skipped=0 unchanged=0 deleted=0 files=0 peak=0 events=0 coalesced=0 durationMs=527 files/s=0.0
INDEXING changes
WATCHING folder-1 new=1 changed=0 skipped=0 unchanged=0 deleted=0 files=1 peak=1 events=2 coalesced=1 durationMs=28 files/s=35.0
INDEXING changes
WATCHING folder-1 new=0 changed=1 skipped=0 unchanged=0 deleted=0 files=1 peak=1 events=3 coalesced=1 durationMs=23 files/s=42.3
INDEXING changes
WATCHING folder-1 new=0 changed=0 skipped=0 unchanged=0 deleted=1 files=0 peak=1 events=4 coalesced=1 durationMs=5 files/s=195.3
STOPPING
STOPPED
STARTING
INDEXING full
WATCHING folder-1 new=0 changed=0 skipped=0 unchanged=0 deleted=0 files=0 peak=0 events=0 coalesced=0 durationMs=258 files/s=0.0
STOPPING
STOPPED
```

Both processes returned 130 after SIGINT. The shutdown hooks printed STOPPED. Windows process destruction can bypass hooks. Restart reconciliation is still required for unfinished work.

**Terminal 2, in order**

```console
$ java -jar seekos.jar search PriorityQueue --db data/demo.sqlite
Matches 1
Graph.java:1
$ java -jar seekos.jar search HashMap --db data/demo.sqlite
Matches 1
Graph.java:1
$ java -jar seekos.jar search PriorityQueue --db data/demo.sqlite
Matches 0
$ java -jar seekos.jar search HashMap --db data/demo.sqlite
Matches 0
$ java -jar seekos.jar search HashMap --db data/demo.sqlite
Matches 0
```

After restart the files table was empty, integrity_check returned ok and foreign_key_check returned no rows. WatchJarIT separately verifies that a nonempty match survives process termination.

**Additional Linux stress check** · A one-slot queue, four workers and 45 ms debounce watched a synthetic root containing a nested file, file and directory symlinks to external data and a database named index.txt. Removing traversal permission on a child produced a failed reconciliation and preserved its old word. After restoring permission, the harness created 500 files, deleted 250 and rewrote the other 250. It checked the entire expected term set, including absence of external content. The final count was 251 files with integrity_check ok. The service observed a peak of four active workers. This exercised the coalescing fallback. The test suite injects the overflow recovery signal directly. An actual OS-level overflow was not forced.

## Small reproducible experiment

After building, run `python3 tools/benchmark.py` from the project root. Python 3 is optional and only used by the benchmark. It creates UTF-8 fixtures in a temporary directory, then launches a fresh JVM with a fresh DB for every worker count. Queue capacity is 64. Time includes process startup, scanning and commit. Generation and checking are outside the index timer. Sorted triples of relative path, word and first line had to match exactly.

Raw CSV from the final code run, milliseconds

```csv
files,workers,generation_ms,index_ms,postings
100,1,4.0,383.4,600
100,2,4.0,469.0,600
100,4,4.0,406.8,600
1000,1,29.8,607.7,6000
1000,2,29.8,568.6,6000
1000,4,29.8,546.6,6000
5000,1,126.7,951.9,30000
5000,2,126.7,1019.2,30000
5000,4,126.7,957.5,30000
```

One observation per configuration, fixed 1/2/4 order, no cache eviction. Generation time repeats for the same input. Four workers finished the 1,000-file observation sooner. One worker was slightly faster than four at 5,000. JVM startup, warm file caches, scheduling and serialized SQLite work matter for tiny files. Do not infer a general speedup from these observations. These are end-to-end timings, distinct from the service's per-commit processing rate.

No macOS or Windows runtime, installer, network filesystem, power loss or extended soak test was executed here. The existing CI matrix is configured for all three operating systems. No GitHub action was triggered by this work.
