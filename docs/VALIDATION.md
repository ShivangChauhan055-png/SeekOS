# SeekOS 1.0.0 release candidate · 22 December 2026

Debian 13 x86_64, OpenJDK and jpackage 21.0.13.1, Maven Wrapper 3.9.11, dpkg-deb 1.22.22. The build used a matching full JDK including jmods in a temporary workspace. No machine-wide changes were required.

| `sh ./mvnw clean verify` | Unit | Integration | Total | Failures / errors / skipped |
| --- | ---: | ---: | ---: | --- |
| Uploaded Phase 6 baseline | 117 | 8 | 125 | 0 / 0 / 0 |
| Candidate, standard | 121 | 10 | 131 | 0 / 0 / 0 |
| Candidate, desktop profile | 121 | 10 | 131 | 0 / 0 / 0 |

All original tests and CI are preserved. ReleaseTest and DistributionIT add six checks. An initial new test attempted to initialize a desktop class under the deliberately restricted CLI classpath. It now checks archive contents and launcher metadata without loading the UI. The classpath warning for JavaFX during early native tests was resolved by linking the platform modules.

| Host and format | Build | Image launch | Installer made | Install | Installed launch | Offline | Uninstall | SHA-256 | Signing |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Linux x86_64 portable tar | Pass | Window + engine | n/a | n/a | n/a | See DEB twin | n/a | Pass | Unsigned |
| Linux x86_64 DEB | Pass | Extracted window + engine | Pass | Blocked | Pending | Extracted engine only | Pending | Pass | Unsigned |
| Linux x86_64 RPM | Pending | Same image target | Pending | Pending | Pending | Pending | Pending | Pending | None |
| macOS arm64 app | Pending | Pending | n/a | n/a | n/a | Pending | n/a | Pending | None verified |
| macOS arm64 DMG | Pending | Pending | Pending | Pending | Pending | Pending | Pending | Pending | None verified |
| Windows x64 portable ZIP | Pending | Pending | n/a | n/a | n/a | Pending | n/a | Pending | None |
| Windows x64 EXE setup | Pending | Pending | Pending | Pending | Pending | Pending | Pending | Pending | None |
| Windows x64 MSI | Pending | Pending | Pending | Pending | Pending | Pending | Pending | Pending | None |

Pending means untested. No signing credentials were used. A local macOS toolchain may apply ad-hoc signing. Developer ID, notarization, Windows publisher trust and public release remain unverified.

## Observed locally

- `sh packaging/package.sh deb --window` ran on Xvfb. Smoke tests ran outside the checkout, using new Unicode paths, no JAVA_HOME and no external Java on PATH. CLI sanity check in its own JVM with `java -jar target/seekos.jar examples "binary search"` returned `Algorithms.txt:1`. Python packaging tests passed (4). The benchmark audit checked 1,600 samples from the two hosts.
- A packaged window was exercised interactively during development before the final diagnostic home safeguard. Checked the empty state, Try demo, both themes, Java and PDF previews, ranking, Settings and Performance, repeated lookup, live create/edit/rename/delete, pause/resume, folder removal with sources retained, quit and restart with persisted preferences. The Linux screenshot shows that run. The virtual display emitted GTK and network-interface diagnostics. Native desktop menu integration is still open.
- A copy of a synthetic Phase 6 profile, with root paths redirected to temporary copies, reopened at schema 2 with 3 folders, 9 files and 6 matches. Integrity passed with zero foreign-key violations. No personal profile was used.
- The final packaged self-test checked 3 roots and 9 files. `binary search` gave 6 results with BinarySearch.java line 3 first and Algorithms.pdf page 2. `getOrDefault`, `calls:getOrDefault` and `method:getOrDefault` gave 3, 2 and 1. `deadlock type:pdf` matched page 3. Source reading, PDF pixels, cache reuse and JavaFX window initialization passed. Individual query assertions used the engine and desktop result model.
- Inspected package name, version, architecture, desktop entry, launcher and icon. Compared extracted DEB application payload against the portable tar byte for byte. The extracted DEB launcher passed the engine test with outbound connections denied, and separately passed the Xvfb window test. Full disconnected GUI operation remains pending. An unprivileged disposable dpkg root could not change file ownership. Extraction does not establish installation.
- rpmbuild was unavailable. Tool downloads timed out, including four uncached transitive artifacts for the development-only `javafx:run` plugin. That goal remains to be rerun on a connected development machine with a fresh profile. Native JavaFX and Maven verification ran independently. No hosted Actions or native Mac/Windows jobs were executed here.

## Reproduce and finish

Follow [native host setup](PACKAGING.md) and [installer commands and smoke checklist](INSTALL.md). On a clean Mac run `sh packaging/package.sh all --window` and `hdiutil verify target/release/SeekOS-1.0.0-macos-arm64.dmg`. On Windows use `.\packaging\package.ps1 -Target all -Window`. Test each installer in its own clean VM. On Ubuntu use `xvfb-run -a sh packaging/package.sh all --window`. On Fedora use `sh packaging/package.sh rpm --window`. Check hashes and test disconnected launch, menu icon, update safety and uninstall manually. Only test disposable installations.

---

# Phase 6 validation · 22 December 2026

Debian 13 x86_64, OpenJDK 21.0.13.1, Maven Wrapper 3.9.11. Temporary Maven cache and network settings stayed outside the source tree. Run `sh ./mvnw clean verify` in the root with Java 21.

| Working tree | Surefire | Failsafe | Total | Failed | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Uploaded Phase 5 Updated, before edits | 94 | 7 | 101 | 0 | 0 | 0 |
| Phase 6 | 117 | 8 | 125 | 0 | 0 | 0 |

Both reported BUILD SUCCESS. The original workflow, Windows UTF-8 handling in Phase4JarIT and all original tests are unchanged. The additional 24 checks comprise RelevanceTest (6), ResultCacheTest (6), CachePublicationTest (5), PerformanceTest (5), SearchBenchmarkTest (1) and RelevanceJarIT (1). They cover scoring, deterministic ties across reopened roots, LRU limits, negative and immutable entries, controlled concurrent misses and late publication, transactional failure, metadata, watcher, filtering, resets, synthetic line-match parity and packaged CLI order.

```text
$ java -jar target/seekos.jar examples "binary search"
Indexed 3 files | Skipped 0 | Matches 1
Algorithms.txt:1
```

## Linux desktop exercise

Ran `sh ./mvnw javafx:run` with an isolated SEEKOS_HOME using Xvfb. Exercised the actual JavaFX window with keyboard, mouse and filesystem input. Try demo produced 9 indexed files in 3 folders. The following values were verified in the running desktop and covered by headless assertions.

| Input | Observed |
| --- | --- |
| binary search | 6 hits, 3 Java, 1 PDF, 2 Notes. First BinarySearch.java line 3. Opened Algorithms.pdf page 2. |
| getOrDefault | 3 hits |
| calls:getOrDefault | 2 hits |
| method:getOrDefault | 1 hit |
| uses:HashMap calls:getOrDefault | 2 hits |
| deadlock type:pdf | Algorithms.pdf page 3 |

- Opened the initial dashboard, changed sort and returned to Relevance. Verified dark and light Performance dialogs at 1440 × 900, including a code and a PDF preview behind the dialog. Reset metrics kept 7 entries and removed samples. Clear cache reduced usage to zero while retaining 9 files and 3 roots. The final text pass refined singular count labels and the reset message.
- Created Probe.txt in a disposable demo root. Searched and repeated liveprobe, edited the content and observed the automatic re-query display the new line, renamed to After.txt and observed that result, then deleted it and saw zero results. No manual clear. Closed the window normally.
- Ran both [synthetic workloads](BENCHMARKS.md) outside the normal build. All warm-up and timed comparisons passed. Raw files are in docs/benchmarks.
- No native Apple Silicon, Windows, Retina scaling, OS file association or remote CI validation for Phase 6. Use the [manual checklist](INTEGRATION.md) before merging. Only local JavaFX and CLI builds were exercised.

---

# Phase 5 validation · 21 December 2026

## Reproducible results

Debian GNU/Linux 13 x86_64, OpenJDK 21.0.13.1, Maven Wrapper 3.9.11. Dependencies were resolved with a prefilled cache and temporary Maven network settings outside the project. Run `sh ./mvnw clean verify` in each project root.

| Build | Surefire | Failsafe | Total | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Uploaded Phase 4 Updated, before edits | 70 | 6 | 76 | 0 | 0 | 0 |
| Phase 5 | 94 | 7 | 101 | 0 | 0 | 0 |

Both builds reported BUILD SUCCESS. The existing tests and three-OS workflow are preserved, including Phase4JarIT's Windows UTF-8 handling. The first new packaging check incorrectly tried to load desktop classes through the isolated CLI artifact. This was corrected by checking desktop classes and assets during Surefire and inspecting the final JAR during Failsafe. All checks run headlessly.

| New test suite | Checks |
| --- | --- |
| WorkspaceTest, 8 | CLI database reopening, duplicate names, rollback, scoped counts, selection, missing paths, permissions and input validation |
| DesktopStateTest, 7 | Assets, bounds, saved paths, history and clearing, debouncing, late results and shutdown |
| DesktopPreviewTest, 5 | Real fixtures, selected source lines, style spans, bounded sections, rasterized PDF pages, damage and deletion |
| DesktopMonitorTest, 4 | Live edits, pause, manual refresh, resume, folder checks, disconnect, removal, shutdown and restart |
| DesktopPackagingIT, 1 | CLI entry point, SQLite, PDFBox and exclusion of graphical dependencies |

## Executable and desktop checks

- Invoked the shaded CLI in separate JVMs. The original examples returned Algorithms.txt line 1, Frequency.java line 7 and OS.txt line 1. A second index reported three unchanged. SQLite integrity returned ok with no foreign-key violations or duplicate postings.
- Ran the packaged watcher with Java edits, a PDF rename, deletion, SIGINT and a restart. It emitted STOPPED. The resulting empty index passed integrity and foreign-key checks.
- The original CLI demo returned Student.java lines 6 and 14 for the combined use and call, and CS-Notes.pdf pages 1 and 4 for deadlock. The cross-page query `deadlock binary type:pdf` produced zero results. All five files were unchanged on refresh.
- GUI launch from a project path containing a space initially failed to load local fonts from encoded URLs. Loading the TTF resources through classpath streams corrected the failure. The demo then opened in the spaced path.
- Launched `sh ./mvnw javafx:run` with an isolated profile on a Linux Xvfb display. Used actual window input and captured the content area at 1440 × 900. Inspected the supplied dark and light references at logical scale, then corrected icon scaling, paragraph gutters, PDF snippet alignment and status text. See [visual notes](DESIGN.md).
- Used Try demo, inspected the six binary search hits, selected source and PDF, opened full readers, moved between pages, zoomed, copied content, tried an incomplete filter, opened settings and keyboard help, checked Starred, Recent, folder scope, tabs and responsive layouts. Resized to 1280 × 800, 1366 × 768, 1920 × 1080 and 760 × 640. At the smallest size a click opened the standalone reader.
- With monitoring paused, a new disposable file containing `liveprobe` stayed absent. Resume showed one hit. Changing the content removed it. Closed the window and relaunched against the same profile. Light mode, three roots, two existing stars and saved queries returned. The screenshots reflect further actions, including a third star.

## Remaining checks

Run [the manual checklist](INTEGRATION.md) on macOS arm64, Windows and a regular Linux desktop. Native file chooser behavior, external file associations, reveal, display scaling, OS window controls and cross-monitor placement depend on the host. Xvfb cannot certify these. GitHub Actions was not triggered. No performance measurements or installer claims are made. Historical checks below refer to the earlier release.

---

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
- A separate watch JVM ran on a temporary folder. Search JVMs read the same SQLite database after each committed change. See [the exact Mac commands](INTEGRATION_PHASE4.md). After Ctrl+C via SIGINT, both the watcher and the restart printed STOPPING and STOPPED and returned signal status 130. SQLite reported `integrity_check = ok`, no foreign-key violations and zero remaining files.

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
