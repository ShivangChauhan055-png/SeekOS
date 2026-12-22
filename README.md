# SeekOS

**Find a Java call, a line in your notes or a PDF page across selected folders, offline.**

Search `uses:HashMap calls:getOrDefault` to find Java files that use the type and call the method. Switch to `method:getOrDefault` to see declarations. With **Try demo**, these searches return two files and one file respectively. A plain keyword also finds text in comments.

![SeekOS running from the bundled Linux image with BinarySearch.java selected at line 3](docs/images/SeekOS-Linux.png)

## Start here

**1.0.0 release candidate** · [Installation and removal](docs/INSTALL.md) · [Platform evidence](docs/VALIDATION.md) · [Build packages](docs/PACKAGING.md) · [Changelog](CHANGELOG.md)

This repository contains source and native build automation. No public download or signed release is implied. Use the evidence table before choosing an artifact. A packaged image includes its Java runtime. A source build needs JDK 21, a graphical desktop for the UI and the Maven Wrapper. First build requires dependency downloads.

| Platform | Native build targets |
| --- | --- |
| macOS Apple Silicon | SeekOS.app and DMG |
| Windows x64 | SeekOS.exe in a portable folder, EXE setup and MSI |
| Linux x86_64 | Portable application directory, DEB and RPM |

Run in the project root on macOS or Linux.

```sh
sh ./mvnw clean verify
sh ./mvnw javafx:run
```

On Windows PowerShell run `.\mvnw.cmd clean verify` followed by `.\mvnw.cmd javafx:run`. To build native images and installers, use `sh packaging/package.sh all --window` or `.\packaging\package.ps1 -Target all -Window` with the [native prerequisites](docs/PACKAGING.md).

Choose **Try demo** in an empty library, or add a project folder. Try `binary search`. In the demo, six hits span three Java files, two notes and page 2 of Algorithms.pdf. Select a row to preview it. Enter opens the reader. Ctrl+K or ⌘K focuses search.

![PDF preview in light mode](docs/images/SeekOS_Phase5_Light.png)

## What can I search?

| Query | Match |
| --- | --- |
| `binary search` | Both words in a single text file or on the same PDF page |
| `deadlock type:pdf` | Matching PDF pages, including page 3 in Try demo |
| `calls:getOrDefault` | Method call expressions in Java source |
| `method:getOrDefault` | Method declarations |
| `type:md` | Markdown files in the selected scope |

Keywords are case-insensitive whole tokens. Java identifiers are case-sensitive. Filters are combined with AND. JavaParser checks syntax in a file. It cannot prove a receiver's resolved type. PDFBox extracts selectable text. There is no OCR. The usual limits are 2 MiB for UTF-8 Java, TXT and Markdown and 32 MiB, 300 pages, 64,000 characters per page and 1,000,000 characters per PDF. See [query syntax and limits](docs/PHASE4.md).

## Independent CLI

```sh
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar index demo --db .local-data/demo.sqlite
java -jar target/seekos.jar search "calls:getOrDefault" --db .local-data/demo.sqlite
java -jar target/seekos.jar search "binary search" --db .local-data/demo.sqlite --sort relevance
java -jar target/seekos.jar watch demo --db .local-data/demo.sqlite
```

The one-shot example prints `Algorithms.txt:1`. Persistent CLI searches use the SQLite file across processes. Relevance is opt-in in the CLI. Stop watch with Ctrl+C. The terminal samples and desktop demo contain different documents.

## How it works

```mermaid
flowchart TD
  A["Selected folders"] --> B["Scanner and watcher"]
  B --> C["Bounded parser workers"]
  C --> D["Single SQLite writer"]
  D --> E["Inverted index and Java symbols"]
  D -->|Committed change| F["Session LRU"]
  G["Desktop query"] --> F
  F -->|Miss| E
  E --> H["Eligible matches"]
  F -->|Hit| H
  H --> I["Scope and ranking"]
  I --> J["Line or page preview"]
```

The custom inverted index stores first-line postings and per-page matches. A read transaction resolves hits and folder identity together. The desktop caches immutable results before tab and folder filtering. Relevance boosts eligible filename matches. A committed edit invalidates cached answers and late requests cannot repopulate an old generation. Settings → Performance shows worker latency, cache activity and indexing state.

## Measurements and tests

On 5,000 synthetic TXT files on an Apple M1, median lookup fell from **135.08 ms** for a full scan to **2.46 ms** with the SQLite index and result caching bypassed. Warm lookup was 0.015 ms at p50. Initial indexing took 795.263 ms. These are earlier engine measurements with a four-query workload. GUI, PDF processing and ranking were outside the lookup timer. [Raw samples, percentiles and limitations](docs/BENCHMARKS.md)

`clean verify` runs the unit and packaged CLI tests. Native builds add an isolated launcher self-test and optional JavaFX window exercise. [Validation log](docs/VALIDATION.md) · [Dashboard](docs/images/Performance-Dark.png)

## Privacy and limitations

Only add folders you intend to index. Hidden and excluded directories and symbolic links are skipped. The local database, extracted text, settings, saved paths and optional query history are **unencrypted**. Disable history to also bypass the desktop cache. Removing a folder detaches its indexed entries and leaves originals on disk. An unavailable folder can retain earlier matches. Run only one writer per profile. No account, external indexing service or telemetry is required.

[Desktop guide](docs/PHASE5.md) · [Storage](docs/PHASE2.md) · [Concurrency](docs/PHASE3.md) · [UI architecture](docs/UI_ARCHITECTURE.md) · [Ranking and cache](docs/PHASE6.md) · [Development reference](docs/README_PHASE6.md) · [Third-party notices](THIRD_PARTY_NOTICES.md)
