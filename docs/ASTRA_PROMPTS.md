# SeekOS | Build prompts

Attach the latest project ZIP to a coding session or open its repository there. Start with the first block. One phase per run. In a fresh session, supply the latest source again. Read docs/PROGRESS.md to see where to resume.

## First message to paste — P2

```text
Act as my senior Java engineer and pair programmer. Implement the next working milestone of SeekOS in the provided project now.

Open the attached ZIP or repository. Locate the root containing pom.xml, mvnw, src and docs. Inspect README.md, docs/PROGRESS.md, docs/ASTRA_PROMPTS.md and the current implementation. If the source is missing, tell me exactly which attachment is missing. Preserve the existing project and my edits.

Follow the engineering rules in docs/ASTRA_PROMPTS.md. Run the P1 baseline first. Then complete P2 only, including real source edits, tests, documentation, validation and the handoff. Keep the old CLI invocation working. The new index and search commands must work in separate processes with a persistent local SQLite database. Do not start the desktop or watcher phases yet.

Return the tested project ZIP if using an uploaded archive. If using a connected repo, leave reviewable changes in the workspace. Do not publish anything. Explain your implementation to me in simple Hinglish and give me the exact Mac terminal commands to reproduce the result.
```

## Engineering rules for every phase

- Keep Java 21, Maven Wrapper, package dev.seekos and the existing cross-platform CLI. Inspect the project before changing it. Do the implementation and run it. A planning-only response does not finish a phase.
- For macOS/Linux run sh ./mvnw clean verify. On Windows use .\\mvnw.cmd clean verify. Verify the executable JAR from a fresh process and keep the sample queries working. Baseline from the project root is java -jar target/seekos.jar examples "binary search" returning Algorithms.txt:1.
- Keep data on the user's device. Test using temporary or synthetic fixtures. Only index explicitly selected local folders. Skip excluded paths and symlinks. Never execute indexed source or scripts. Keep private data and paths out of logs, screenshots and Git. Provide a way to remove indexed data without deleting source files.
- Implement our own inverted index, query parsing and ranking logic. Use libraries for file parsing, SQLite access and GUI. Pin compatible dependency versions. Keep the solution easy for a Java student to explain. Use no external services for desktop search.
- Maintain a single repository. Add components when required. Keep dependencies between CLI, UI, engine, storage and platform adapters explicit. Do not introduce a web server, microservices, login or cloud database.
- Prefer small, readable classes. Handle paths with spaces, Unicode and platform-specific separators. Never hardcode a Mac username or absolute path. Keep the repository free of generated databases, secrets and target output.
- Preserve existing unrelated changes. Do not push, publish, sign, delete user files or change system configuration. Diagnose and fix failures within the current scope. Document environmental blockers precisely without reporting a false pass.
- Finish with the handoff below. Stop at the requested phase.

## P2 — SQLite persistence and explicit refresh

Keep the existing one-shot CLI for comparison. Extract reusable tokenization and scanning logic so both implementations agree. Add a storage interface and SQLite via a pinned JDBC driver. Use standard JDBC prepared statements, schema versioning, foreign keys enabled per connection, and transactions. Package runtime dependencies so java -jar target/seekos.jar works on a clean JDK 21 machine. If shading, preserve JDBC services and native resources.

Support these additional commands from the project root. Create the database parent directory if missing.

```sh
java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
java -jar target/seekos.jar search "binary search" --db .local-data/demo.sqlite
java -jar target/seekos.jar search "getOrDefault" --db .local-data/demo.sqlite
java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
```

- Model roots, files, terms and postings. Give each root a normalized path and each file a unique path within its root. Persist file metadata, normalized words and first matching line per file and term. Use indexes for term lookup and file updates. Reserve extension points for later page and symbol matches.
- Reading the persisted index must not walk source directories or rebuild the index. On explicit re-index, detect unchanged files and report new, changed, skipped, unchanged and deleted counts. Do not delete valid records when a root is missing or a folder scan fails. Exclude the database and its sidecars. Keep roots separate.
- Store the new postings and file metadata atomically. If a write fails, preserve the last committed version and report the failure. A missing DB on a search must give a clear error instead of silently creating an empty DB.
- Test actual SQLite files in temporary folders, closing and reopening connections. Cover repeat index, edited and deleted files, a missing root, path spaces, Unicode, two roots with the same relative filename, failed updates and parity with P1. Run the new commands as distinct processes and report observed results.
- Acceptance requires the second query process to return the correct line without rescanning, the repeat index to produce zero duplicate postings, and the existing P1 tests and demo to stay green.

## Prompt for P3 onward

Paste this block, replacing P3 with the phase you actually want.

```text
Continue SeekOS from the latest attached code or repository. Inspect the README, docs/PROGRESS.md and docs/ASTRA_PROMPTS.md. Apply the engineering rules and implement P3 only. Verify the baseline, edit the project, complete that phase's tests and acceptance checks, then follow the handoff checklist. If a prerequisite is incomplete, fix that prerequisite before depending on it and report it. Explain the changes in simple Hinglish. Leave unrelated work intact.
```

## P3 — Background indexing and updates

Introduce a bounded job queue, a limited parser pool and one SQLite writer. Add a long-running watch command with clean cancellation and a deterministic integration test. Register new subdirectories, coalesce rapid saves, handle create, modify, delete, rename and overflow. Reconcile missed changes at startup. Make sure older work cannot overwrite a more recent edit. Keep transactions short, avoid busy waiting and close resources on shutdown. Show an edit becoming searchable without restarting, and show a deleted match disappearing. Test burst updates, failed reads and partial scans. Measure queue depth without logging file content.

## P4 — Real Java and PDF search

Add pinned JavaParser and PDFBox dependencies. Store typed matches with line or page numbers. Define uses:HashMap as a Java type use, calls:getOrDefault as a syntactic call and type:pdf as a file-type filter. Combine filters by file. Explain the difference between matching within one file and resolving the method receiver. Support malformed source with explicit fallback behavior. Text PDFs must be indexed page by page. Flag scanned or encrypted pages without making up text. Test a Java comment versus an actual call, a declaration versus a call, a multi-page PDF with known matches, and the two queries below. Add a small generated test fixture if needed.

- uses:HashMap calls:getOrDefault
- deadlock type:pdf

## P5 — JavaFX desktop

Add JavaFX 21 with a documented Maven run command. Both CLI and desktop must reuse the same engine. Create an accessible, keyboard-friendly layout with a prominent search field, folder and file-type filters, ranked result list, line/page preview, clear indexing status, cancellation, dark/light theme and empty/error states. Provide folder selection and removal, index reset with confirmation, and a safe reveal-in-folder action. Never run database work or parsing on the UI thread. Keep real progress visible. Test the UI model, run a smoke test where a display is available and report which platforms were actually opened. Preserve CLI startup and packaging.

## P6 — Ranking and measurements

Implement documented ranking with mandatory filter matches, exact filename boost and deterministic tie-breaking. Add top K selection with a min-heap if useful. Add a bounded LRU result cache keyed by normalized query, filters and index generation. Verify invalidation on changes. Show actual indexed count, indexing progress, query latency and cache hits. Provide a repeatable synthetic TXT benchmark comparing equal results against a full scan. Record machine, dataset, first indexing cost, storage size, cold/warm p50 and p95. Include commands and raw results. Do not claim unmeasured speedups.

## P7 — Desktop distribution

Keep the CLI available and create a desktop launcher. Use jpackage on each target OS with the appropriate JavaFX runtime and SQLite native libraries. Use a CI matrix for Windows, macOS and Linux. Name packages by version, OS and CPU architecture. Start with an app-image smoke test, then prepare the supported native installers. Add install/uninstall instructions, checksums, privacy information, troubleshooting and a release checklist. Report which packages have been built, launched and tested on which systems. Mark unsigned or unverified artifacts accurately. No publication or signing without my explicit instruction.

## Handoff at the end of every phase

1. Update docs/PROGRESS.md and README.md with working behavior, exact run commands, limitations and next phase. Keep the original demo and regression tests.
2. Show changed files, test count, commands, actual output and what could not be verified. Include a short manual validation checklist for my Mac.
3. Explain the main classes, one data-flow example, a design trade-off and three interview questions with short English answers. Explain the rest in Hinglish.
4. For an archive, return a fresh versioned ZIP with a single SeekOS folder, wrapper files including .mvn, docs, sources, samples and CI. Omit .git, target, local databases, credentials and personal files. For a connected project, provide a change summary and suggested commit message.
5. Stop before the next phase. Keep OCR, semantic search, Word document support, global shortcuts and the download site for separate follow-up tasks.
