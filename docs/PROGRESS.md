# SeekOS progress

**Current** · P7, SeekOS 1.0.0 release candidate
**Release gate** · Native validation, redistribution review and manual approval
**Product** · Offline desktop search for Windows, macOS and Linux

| Phase | Deliverable | Status |
| --- | --- | --- |
| P1 | UTF-8 folder scan, in-memory AND query, first matching line, CLI | Implemented |
| P2 | SQLite storage, restart persistence and explicit refresh | Implemented |
| P3 | Background workers, file watcher, safe updates | Implemented |
| P4 | Java AST filters, precise code lines and text PDF page search | Implemented |
| P5 | JavaFX desktop search, preview, folder management and settings | Implemented |
| P6 | Ranking, bounded cache, dashboard and benchmarks | Implemented |
| P7 | Platform builds, installer tests and release documentation | Candidate, host checks pending |

## P1 evidence

- Linux, Java 21 and Maven 3.9.11. Eight JUnit tests passed.
- Query binary search in examples returns Algorithms.txt at line 1.
- Query getOrDefault in examples returns Frequency.java at line 7.
- Java source is indexed as ordinary text. Comments can match. Each command rebuilds the in-memory index.
- Windows and macOS have CI jobs configured. No results on these platforms have been observed yet.

For every phase record the date, changed behavior, verification commands and outcomes, limitations and the next open task. Keep the README in sync with the working version.

## P2 evidence · 18 December 2026

Linux x86_64, Debian OpenJDK 21.0.13.1, Maven 3.9.11. The first download via wget failed certificate validation here. The build used the wrapper's checksum-verified Maven ZIP, the environment's trusted proxy CA and temporary Maven settings outside the project. No wrapper or machine trust settings were changed.

Before editing, `sh ./mvnw clean verify` passed all 8 original tests. Both original example invocations returned their expected lines. The P2 build used the same command. All 25 tests passed with zero failures, errors or skips.

| Suite | Count | Checks |
| --- | ---: | --- |
| SearchTest | 6 | Original search semantics, traversal, errors and deletions |
| SeekOsCliTest | 2 | Original result and exit codes |
| SqliteIndexStoreTest | 14 | Reopen, parity, Unicode, duplicate guards, same-time edits, timestamps, mixed updates, empty/missing roots, failed reads, scoped deletion, real rollback, schema and exclusions |
| SeekOsJarIT | 3 | Native resources, distinct JVMs with source moved, CLI errors and missing database |

Commands and observed stdout from separate processes, from the project root with a fresh demo database

```console
$ sh ./mvnw clean verify
[INFO] Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
$ java -jar target/seekos.jar examples "binary search"
Indexed 3 files | Skipped 0 | Matches 1
Algorithms.txt:1
$ java -jar target/seekos.jar examples "getOrDefault"
Indexed 3 files | Skipped 0 | Matches 1
Frequency.java:7
$ java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
New 3 | Changed 0 | Skipped 0 | Unchanged 0 | Deleted 0 | folder-1
$ java -jar target/seekos.jar search "binary search" --db .local-data/demo.sqlite
Matches 1
Algorithms.txt:1
$ java -jar target/seekos.jar search "getOrDefault" --db .local-data/demo.sqlite
Matches 1
Frequency.java:7
$ java -jar target/seekos.jar search "deadlock" --db .local-data/demo.sqlite
Matches 1
OS.txt:1
$ java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
New 0 | Changed 0 | Skipped 0 | Unchanged 3 | Deleted 0 | folder-1
```

Build output above is abridged. The demo DB after repeat indexing held 1 folder, 3 files, 43 terms and 46 postings. The grouped duplicate count was 0. SQLite integrity_check returned ok and foreign_key_check returned no rows.

A synthetic Linux test confirmed symlinks were ignored, a symlink root was refused, and an inaccessible child directory failed refresh while preserving the previous match. The JUnit rollback test forces SQLite to abort a posting insert after metadata and posting changes, verifies the old hash and hits, removes the trigger and retries successfully.

### Changed files

- Modified `pom.xml`, `README.md`, this progress log, `cli/SeekOsCli.java`, `search/FolderScanner.java` and `search/TextIndex.java`.
- Added `search/Tokenizer.java`, `storage/IndexStore.java`, `storage/IndexSchema.java`, `storage/SqliteIndexStore.java`, `storage/FolderRefresh.java`, test files `storage/SqliteIndexStoreTest.java` and `cli/SeekOsJarIT.java`, and [PHASE2.md](PHASE2.md). Java paths start under the respective `dev/seekos` package.
- Both original tests, wrapper, hidden configuration, examples, setup guide, prompts and CI workflow remain unchanged.

### Mac verification checklist

1. Follow the [README](../README.md) in a fresh copy. Confirm Java 21, both test totals, three sample matches and the unchanged count.
2. In that disposable copy run `printf '\nprobe_unique\n' >> examples/OS.txt`. Repeat the index command. Expect one changed file. Search for `probe_unique` using the same database.
3. Move this sample outside the root with `mv examples/OS.txt ./OS.saved`. The query still matches until a refresh. Refresh and expect one deletion and zero matches for the probe. Restore using `mv ./OS.saved examples/OS.txt` and use a fresh copy for Git work.
4. Check Git status in your actual checkout before committing. Keep personal databases and build output out of the commit.

The P2 JAR contains macOS arm64 and x86_64, Windows x86_64 and Linux x86_64 SQLite native resources. Only Linux execution was verified here. Mac M1 and Windows execution, performance, concurrent stress and installer behavior remain unverified. Explicit refresh re-reads candidate bytes. The transaction spans the refresh and concurrent writers may contend. Skipped files can show stale results. P3 is the next planned phase. No watchers or UI were implemented.

Suggested commit

```text
feat(index): persist the SeekOS inverted index in SQLite

Add atomic per-folder refresh and read-only search across JVM runs.
Reuse Java tokenization and AND matching, retain the one-shot CLI,
and verify rollback, duplicate prevention and executable JAR packaging.
```


## P3 evidence · 19 December 2026

- The uploaded cumulative P2 archive passed 22 Surefire and 3 Failsafe tests before changes. Baseline one-shot search found Algorithms.txt at line 1.
- Java 21 on Linux x86_64, Maven Wrapper 3.9.11. The wrapper distribution and dependencies were cached from the previous build. The final build used `sh ./mvnw clean verify` and passed 46 Surefire plus 4 Failsafe tests, with zero errors, failures and skips. The same suite was run on a fresh extraction.
- Phase 3 preserves all 25 previous tests. It adds bounded workers, one writer, temporary staging, recursive watch, debouncing, cancellation, statistics and timer-based reconciliation. The underlying four tables remain compatible.
- Separate JVMs verified the live Graph.java demo, clean SIGINT shutdown and restart. A 500-file burst with a one-slot queue recovered after a folder permission failure. The demo DB passed integrity and foreign-key checks.
- [Validation and benchmark](VALIDATION.md) gives actual output, version compatibility and platform limitations. [Phase 3 design](PHASE3.md) covers class responsibilities, thread lifecycle and complexity. [Git handoff](INTEGRATION.md) lists every file change and the proposed PR.
- Only Linux execution was verified in this session. macOS M1 and Windows validation remain open. At the P3 milestone, Java syntax and PDF indexing were still planned.

## P4 evidence · 20 December 2026

- The uploaded P3 baseline passed 46 Surefire and 4 Failsafe tests. All ten original test files remain byte-identical. The P4 build passed 70 Surefire and 6 Failsafe tests on Linux x86_64 with Debian OpenJDK 21.0.13.1. Both builds used `sh ./mvnw clean verify`.
- Added JavaParser 3.28.2, PDFBox 3.0.8, typed result data, AND filters, page previews and schema v2. The original queues, event handling, single writer and custom postings remain in use.
- Verified a real P3 database upgrade, CLI searches after source moves, two-terminal watch behaviour, SIGINT and restart. A permission-denied PDF retained its last committed data. See [validation](VALIDATION.md).
- [Architecture](PHASE4.md) includes the ER diagram and migration contract. [Integration](INTEGRATION_PHASE4.md) includes the release delta, Mac commands and PR details.
- Remaining validation includes macOS arm64 and Windows. The P4 milestone delivered the CLI.

## P5 evidence · 21 December 2026

- The updated P4 baseline passed 70 unit and 6 integration tests. The P5 suite passed 94 unit and 7 integration tests including the original Windows encoding test. See [validation](VALIDATION.md).
- The desktop runs with `sh ./mvnw javafx:run`. A JavaFX session on Linux exercised both themes, full readers, real Java and PDF queries, narrow layouts, monitoring and profile restoration. [Design](DESIGN.md) describes the visual checks.
- Phase 5 retained SQLite schema v2. An isolated application directory holds preferences, saved paths and optional query history. CLI packaging remains separate.
- [Runbook](PHASE5.md) · [Architecture](UI_ARCHITECTURE.md) · [Integration and file manifest](INTEGRATION.md). Native Windows, MacBook M1 and remote CI checks are still pending.

## Phase 6 · 22 December 2026

- Added shared deterministic relevance, indexed CLI opt-in and a bounded generation-aware LRU. Schema v2 and the original CLI behavior remain available. See [design](PHASE6.md).
- Added Settings → Performance with local session metrics, independent Clear cache and Reset metrics controls, and both theme captures.
- Ran `sh ./mvnw clean verify` before changes (101 passes) and after changes (125 passes). Linux JavaFX ran via `sh ./mvnw javafx:run` in a disposable profile. [Verification](VALIDATION.md)
- Ran the isolated [benchmark](BENCHMARKS.md) at 1,000 and 5,000 files. Search and ranking timings are separate. Largest measured query returned 5,000 files.
- Check macOS arm64 and Windows natively. Keep one writer per active profile. P7 will address runtime images, native installers and release validation. No packaging or publishing work was performed in P6.

## Phase 7 · 22 December 2026

- Prepared 1.0.0 as the final planned milestone. Added a dedicated desktop artifact, branded native launchers, bundled runtime, package checks, an independent Actions workflow, checksums and [installation instructions](INSTALL.md). The original CLI, indexing code and schema v2 remain in place.
- Preserved the [development README](README_PHASE6.md). Rechecked both sizes of the earlier [Mac and Linux datasets](BENCHMARKS.md) against the raw samples.
- Debian 13 x86_64 passed the baseline (125 tests), candidate (131 tests) and native Linux image and DEB checks. See [validation and open gates](VALIDATION.md). No remote workflow, signing or publication was performed here.
