<p align="center">
  <img src="src/main/resources/desktop/SeekOS.png" width="72" alt="">
</p>
<h1 align="center">SeekOS</h1>
<p align="center"><strong>Search Java code, notes and PDFs in selected files and folders, offline.</strong></p>
<p align="center">
  <a href="https://github.com/ShivangChauhan055-png/SeekOS/releases/latest"><strong>Download latest</strong></a> ·
  <a href="#try-the-demo">Try the demo</a> ·
  <a href="#how-search-works">Architecture</a> ·
  <a href="#benchmarks">Benchmarks</a> ·
  <a href="docs/INSTALL.md">Install guide</a>
</p>

![SeekOS finds six results across Java source, Markdown, text and PDF files. The preview highlights line 3 of BinarySearch.java.](docs/images/SeekOS-Linux.png)

You remember calling `getOrDefault` somewhere in your practice solutions. Which file was it? Search `calls:getOrDefault` across your projects. Switch to `method:getOrDefault` for declarations, or search `binary search` to see code and revision notes side by side.

## Install

[Open the latest release](https://github.com/ShivangChauhan055-png/SeekOS/releases/latest) and choose one package under **Assets**. The desktop packages include Java 21 and JavaFX.

| Platform | Installer | Portable alternative |
| --- | --- | --- |
| Windows x64 | [Setup EXE](https://github.com/ShivangChauhan055-png/SeekOS/releases/download/v1.1.0/SeekOS-1.1.0-windows-x64-setup.exe) or [MSI](https://github.com/ShivangChauhan055-png/SeekOS/releases/download/v1.1.0/SeekOS-1.1.0-windows-x64-setup.msi) | [ZIP](https://github.com/ShivangChauhan055-png/SeekOS/releases/download/v1.1.0/SeekOS-1.1.0-windows-x64-app-image.zip) |
| macOS on Apple Silicon | [DMG](https://github.com/ShivangChauhan055-png/SeekOS/releases/download/v1.1.0/SeekOS-1.1.0-macos-arm64.dmg) | [App bundle](https://github.com/ShivangChauhan055-png/SeekOS/releases/download/v1.1.0/SeekOS-1.1.0-macos-arm64-app-image.tar.gz) |
| Linux x86_64 | [Debian / Ubuntu](https://github.com/ShivangChauhan055-png/SeekOS/releases/download/v1.1.0/SeekOS-1.1.0-linux-x86_64.deb) or [Fedora](https://github.com/ShivangChauhan055-png/SeekOS/releases/download/v1.1.0/SeekOS-1.1.0-linux-x86_64.rpm) | [Tar archive](https://github.com/ShivangChauhan055-png/SeekOS/releases/download/v1.1.0/SeekOS-1.1.0-linux-x86_64-app-image.tar.gz) |

Use the matching `SHA256SUMS.txt` file to check your download. These packages have no verified publisher signature or Apple notarization. Keep OS protections enabled. See [installation, system requirements and removal](docs/INSTALL.md) or [build from source](#build-from-source).

## Try the demo

In an empty library, select **Try demo**. SeekOS adds nine sample files in three folders. Press **⌘ K** on macOS or **Ctrl K** on Windows and Linux to focus the search bar.

| Search | What to look for in the demo |
| --- | --- |
| `getOrDefault` | Three Java files contain the identifier. |
| `calls:getOrDefault` | Two files call the method, in `Frequency.java` and `Student.java`. |
| `method:getOrDefault` | One file declares it, in `NotesOnly.java`. |
| `binary search` | Six matches. With relevance sorting, `BinarySearch.java` comes first at line 3. |
| `deadlock type:pdf` | The matching text on page 3 of `Algorithms.pdf`. |

Select a result for a preview. Press **Enter** to open the reader. To search your own files, use **+** beside **Sources**.

### Search one PDF

Choose **Add files**, select your PDF and confirm. With one new file, search is scoped to that file automatically. Try a topic like `deadlock` to jump to a matching page. Select **Search** in the sidebar to return to all sources.

- Select one or more PDF, Java, TXT or Markdown files. Only selected paths are indexed. **Add folder** still includes supported files in subfolders.
- File selections persist across restarts. SeekOS listens for changes in the parent directory and filters events to the selected names. A new name requires a new selection.
- Right-click a source to refresh or remove it. Removal keeps the original file. Files already covered by a selected folder are skipped. Remove overlapping selections before adding their whole folder.
- Use an unlocked PDF with selectable text. The default limits include 32 MiB and 300 pages. Scans require external OCR.

Individual file selection requires SeekOS v1.1.0 or later. The v1.0.0 installers support folders only.

<details>
<summary><strong>See the PDF reader in light mode</strong></summary>

![The light theme shows page 2 of Algorithms.pdf with the matching words highlighted.](docs/images/SeekOS_Phase5_Light.png)

</details>

### Query rules

- Keywords match whole tokens, ignoring case. Multiple terms must occur in the same file or, for PDFs, on the same page. They can appear in different sentences.
- Java filters match case-sensitive identifiers using JavaParser. Combine filters with spaces, as in `uses:HashMap calls:getOrDefault`. Both conditions apply to the file. This does not resolve the receiver type of a particular call.
- Filter by `type:java`, `type:pdf`, `type:txt` or `type:md`. PDFBox reads selectable text. Image-only scans require separate OCR.

[Full syntax, supported files and size limits](docs/PHASE4.md)

## How search works

```mermaid
flowchart TD
    A["Selected files and folders"] --> B["Initial scan and file watcher"]
    B --> C["Bounded queue and parser workers"]
    C --> D["Single SQLite writer"]
    D --> E["Inverted index and Java symbols"]
    D -->|Invalidate after commit| G["Session LRU cache"]
    F["Desktop query"] --> G
    G -->|Miss| E
    E --> H["Matching files and pages"]
    G -->|Hit| H
    H --> I["Source filters and ranking"]
    I --> J["Line or page preview"]
```

**Indexing.** Java NIO watches the folders you select. Workers parse Java syntax, extract PDF text by page and tokenize notes. A single writer commits updates to SQLite. The index persists across restarts.

**Keeping results fresh.** A search can start before a file edit and finish after it. SeekOS tracks index revisions so an old query cannot put stale results back into the cache after a commit. The desktop applies source and file-type filters to cached matches before ranking.

**Inspecting performance.** The dashboard reports indexed files, query latency and cache hits. Disable search history to bypass the desktop cache as well.

<details>
<summary><strong>See the performance dashboard</strong></summary>

![SeekOS performance panel with indexed file count, query percentiles and cache activity.](docs/images/Performance-Dark.png)

</details>

## Benchmarks

On an Apple M1 with 5,000 generated TXT files, median lookup took **2.46 ms** using the SQLite index with result caching bypassed. A full scan took **135.08 ms**. Building the index once took 795 ms.

| Files | Full scan p50 | Indexed p50 | Indexed p95 | Warm cache p50 |
| ---: | ---: | ---: | ---: | ---: |
| 1,000 | 25.85 ms | 0.92 ms | 2.39 ms | 0.012 ms |
| 5,000 | 135.08 ms | 2.46 ms | 7.01 ms | 0.015 ms |

Each mode used 80 timed samples across four queries. These measurements cover engine lookup on small synthetic text files. They exclude startup, UI rendering, PDF extraction and ranking. Broad queries can spend more time sorting results than retrieving them.

[Methodology and Linux comparison](docs/BENCHMARKS.md) · [1,000 files](docs/benchmarks/macos-arm64/1000-summary.csv) · [5,000 files](docs/benchmarks/macos-arm64/5000-summary.csv) · [Raw samples](docs/benchmarks/macos-arm64/5000-samples.csv)

## Build from source

Use a full **JDK 21**. The Maven Wrapper downloads dependencies on the first build. Run these commands from the directory containing `pom.xml`. A graphical desktop is required to launch the UI.

**macOS and Linux**

```sh
sh ./mvnw clean verify
sh ./mvnw javafx:run
```

**Windows PowerShell**

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd javafx:run
```

### Command line

After the build, run a one-off search or create a persistent index. The CLI examples use a different set of files from the desktop demo.

```sh
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar index demo --db .local-data/demo.sqlite
java -jar target/seekos.jar search "calls:getOrDefault" --db .local-data/demo.sqlite
java -jar target/seekos.jar search "binary search" --db .local-data/demo.sqlite --sort relevance
java -jar target/seekos.jar watch demo --db .local-data/demo.sqlite
```

The first command should print `Algorithms.txt:1`. Stop the watcher with **Ctrl C**. Use one writer per database.

### Tests and packaging

[CLI checks](.github/workflows/ci.yml) run Maven verification on Windows, macOS and Linux. [Native packages](.github/workflows/package.yml) builds each desktop bundle on its target OS, exercises the engine and opens a test window with external Java removed from the search path. The workflow inspects each package and verifies the release checksums.

[Build native installers](docs/PACKAGING.md) · [Run history](https://github.com/ShivangChauhan055-png/SeekOS/actions/workflows/package.yml)

## Privacy

Search runs locally without an account. The SQLite index, extracted text, file paths, preferences and optional history are **unencrypted**. Choose files and folders accordingly. Removing a source from the library leaves the original files on disk. A disconnected folder may still show earlier matches.

## Engineering notes

[Storage](docs/PHASE2.md) · [Concurrency](docs/PHASE3.md) · [Desktop architecture](docs/UI_ARCHITECTURE.md) · [Ranking and caching](docs/PHASE6.md) · [Third-party notices](THIRD_PARTY_NOTICES.md)
