# SeekOS

**Search Java code, notes and text PDFs across local folders.** SeekOS is a local Java 21 desktop app and CLI with a custom inverted index, SQLite persistence and recursive file monitoring. It can find a real method call, distinguish it from a declaration, or show the page of a revision PDF that contains all your keywords.

[Desktop guide](docs/PHASE5.md) · [UI architecture](docs/UI_ARCHITECTURE.md) · [Design](docs/DESIGN.md) · [Query guide](docs/PHASE4.md) · [Test evidence](docs/VALIDATION.md) · [Mac and Git integration](docs/INTEGRATION.md) · [Progress](docs/PROGRESS.md)

![SeekOS in dark mode with the matching Java source line](docs/images/SeekOS_Phase5_Dark.png)

## Relevance and performance

Desktop Search now orders keyword matches by **Relevance**. With `binary search`, a matching BinarySearch.java ranks ahead of a generic Notes.txt. Both words must still match. Default, File name and File type remain selectable. Blank catalogs, filter-only searches and Recent retain their established default behavior. [Scoring and cache design](docs/PHASE6.md)

Open **Settings → Indexing → Performance** to see real folder and file counts, watcher state, last batch, latency and LRU activity. Clear cache releases results. Reset metrics keeps cached results. Disabling search history also clears and bypasses the result cache. Use one writer per active profile. Schema v2 is unchanged.

![Performance dashboard over the matching Java line](docs/images/Performance-Dark.png)

[Reproduce the 1k and 5k benchmarks](docs/BENCHMARKS.md) · [Light dashboard](docs/images/Performance-Light.png) · [Phase 5 integration archive](docs/INTEGRATION_PHASE5.md)

## Try it

Use JDK 21 in the directory containing `pom.xml`. On macOS with several JDKs installed, select Java 21 first.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
sh ./mvnw -v
sh ./mvnw clean verify
sh ./mvnw javafx:run
```

On Linux run the same wrapper commands with JDK 21 on PATH. On Windows PowerShell run `.\mvnw.cmd clean verify` followed by `.\mvnw.cmd javafx:run`. The wrapper downloads Maven 3.9.11 and required artifacts on first use. The shaded JAR includes SQLite JDBC, JavaParser and PDFBox. It needs a Java runtime and a writable temporary directory. Indexing and search work offline.

Choose **Add folder** or use **Try demo** in an empty library. Demo copies nine files into a separate local directory and indexes them through the real engine. Search `binary search` to see three Java matches, a PDF page and two notes. Select Algorithms.pdf to read the page. Use `calls:getOrDefault` to distinguish method calls from similar text. Use the bottom-left control to pause or resume monitoring.

![SeekOS light theme showing a rendered PDF with page-level matches](docs/images/SeekOS_Phase5_Light.png)

The desktop uses a private local directory by default. Set `SEEKOS_HOME` to an absolute, writable directory outside the checkout for a separate session. The index, paths, stars and enabled history are **unencrypted**. No cloud service or account is required. See [desktop data and recovery](docs/PHASE5.md).

## Command line

The following commands use the original, smaller `demo/` input and a separate database. The shaded CLI runs independently of JavaFX. The Maven GUI goal loads platform-specific native libraries.

```sh
java -jar target/seekos.jar index demo --db .local-data/phase4.sqlite
java -jar target/seekos.jar search "getOrDefault" --db .local-data/phase4.sqlite --sort relevance
java -jar target/seekos.jar search "getOrDefault" --db .local-data/phase4.sqlite
java -jar target/seekos.jar search "method:getOrDefault" --db .local-data/phase4.sqlite
java -jar target/seekos.jar search "uses:HashMap calls:getOrDefault" --db .local-data/phase4.sqlite
java -jar target/seekos.jar search "deadlock type:pdf" --db .local-data/phase4.sqlite
```

On the supplied demo, ordinary text finds two files. The method declaration is in `NotesOnly.java`. The combined query finds one file.

```text
Matches 1
Student.java:6 | uses:HashMap@6 | calls:getOrDefault@14
```

The PDF query returns two previews from `CS-Notes.pdf`, pages 1 and 4. Repeat the index command to see five unchanged files. Use the [isolated watcher walkthrough](docs/INTEGRATION.md) to edit disposable copies.

## Search rules

| Input | How SeekOS matches |
| --- | --- |
| `binary search` | Whole words, any order, case-insensitive. Both must occur in one file or on one PDF page. |
| `type:java`, `type:txt`, `type:md`, `type:pdf` | Filter by extension. A type alone lists each matching file once. |
| `class:Student method:binarySearch` | Both declarations in one source file. |
| `uses:PriorityQueue`, `calls:sort`, `imports:java.util.HashMap` | Exact Java names in the requested syntax category. |
| `type:pdf deadlock binary` | No results in the demo. The terms occur on separate pages. |

Separate operands with spaces. Quote the entire query in your shell. Java names are case-sensitive. Operators and file types ignore case. A colon introduces a filter. Phrase matching and Java type resolution remain unsupported. Indexed CLI ranking is opt-in with `--sort relevance`. A receiver and a type in the same file may be unrelated. See `java -jar target/seekos.jar --help` for all operators.

## Three ways to index

```sh
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
java -jar target/seekos.jar search "deadlock" --db .local-data/demo.sqlite
java -jar target/seekos.jar watch examples --db .local-data/demo.sqlite --threads 4 --queue-size 100 --debounce-ms 400
```

- The legacy two-argument command scans UTF-8 text, Markdown and Java in memory. It prints `Algorithms.txt:1` for the first example.
- `index` refreshes one root. Repeat with a second folder and the same DB to add it. `search` uses the last committed index across all registered folders, including after restart. Multiple roots get virtual prefixes such as `folder-2`.
- `watch` accepts one or more disjoint roots. It registers directories, reconciles, processes saves and repairs missed events periodically. Search in another terminal. Wait for WATCHING after a save. Ctrl+C ends monitoring. Pending changes can be recovered at restart.

| Option | Default | Range |
| --- | --- | --- |
| `--threads` | CPUs minus one, clamped to 1–4 | 1–16 |
| `--queue-size` | 64 | 1–4096 |
| `--debounce-ms` (watch) | 400 | 1–60000 |
| `--reconcile-seconds` (watch) | 60 | 1–86400 |

## Upgrading an existing index

Stop older writers. Make a consistent backup with all connections closed. Run `index` or `watch` once for **each original folder** against its existing DB. The first writer upgrades schema 1 to 2 transactionally. It marks old Java rows for analysis even with identical bytes. Other roots keep ordinary search and receive symbols when refreshed. Older binaries cannot use v2. The [migration guide](docs/PHASE4.md) covers recovery.

## Limits and privacy

- UTF-8 text files have a 2 MiB cap. A malformed Java file can still match text. It contributes no partial symbols. Hidden descendants, links, build output, dependencies and the database sidecars are excluded.
- The default PDF ceilings are 32 MiB, 300 pages, 64,000 characters per page and 1,000,000 per document. [Configure the limits](docs/PHASE4.md) with JVM properties. Scans without text have no keyword hits. Encrypted, malformed and over-limit documents can be rejected. PDFBox may recover some damaged files.
- Failed file reads can leave previously committed results visible. A partial traversal cancels publication. Reconcile after permission changes. Watch timing depends on the OS.
- Use a local disk and one watcher per DB. SQLite stores paths, words, line references, Java symbols and **extracted PDF text in plaintext**. Keep the DB, WAL, SHM, temporary files and logs private. Use a separate index for demos. Exit codes are 0 for success, 1 for I/O or storage errors and 2 for usage errors.

## Project history

[Original setup](docs/SETUP.md) · [SQLite design](docs/PHASE2.md) · [Concurrency](docs/PHASE3.md) · [Engineering prompts](docs/ASTRA_PROMPTS.md)

GitHub Actions is configured for Linux, Windows and macOS on Temurin 21. The recorded Phase 6 runs used Linux x86_64. Native macOS and Windows checks remain open. OCR, semantic search and installers remain outside Phase 6. Phase 7 will address distribution. The included Apache Maven Wrapper 3.3.4 scripts use the [Apache 2.0 license](.mvn/wrapper/LICENSE.txt).
