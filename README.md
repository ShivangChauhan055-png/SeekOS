# SeekOS

A local search engine for notes and code. This starter implements a command-line search over a small, explicitly selected folder. The desktop app, SQLite persistence and structured code search are planned.

**Start here** · [Mac & GitHub setup](docs/SETUP.md) · [Astra prompts](docs/ASTRA_PROMPTS.md) · [Progress](docs/PROGRESS.md)

## Quick demo

Use a JDK 21 installation. Run from the directory containing pom.xml. Maven Wrapper downloads Maven 3.9.11 and test/build dependencies on first use. Searches run locally without network access.

macOS or Linux

```sh
sh ./mvnw clean verify
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar examples "getOrDefault"
```

Windows PowerShell

```powershell
.\mvnw.cmd clean verify
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar examples "getOrDefault"
```

Expected first result

```text
Indexed 3 files | Skipped 0 | Matches 1
Algorithms.txt:1
```

The second query returns Frequency.java at line 7. To search another small folder, replace examples with its quoted path. Use only a directory you intend to index.

## What works

- Java NIO recursively walks a folder and reads UTF-8 TXT, MD and Java files up to 2 MiB each.
- An in-memory inverted index associates a term with each matching relative path and its first matching line.
- Queries use case-insensitive, whole-token AND. Terms can occur on separate lines. The displayed line is the first line containing any of those terms in a matching file.
- Results are sorted by relative path. A valid query with no matches exits with 0, a folder error with 1 and invalid arguments with 2.
- Dot-prefixed descendants, build, target, node_modules and out directories, unsupported formats and links encountered during traversal are ignored. Skipped counts oversized files and failed reads or visits.
- The example source files are read as text. The starter does not run code found in selected folders.

## Design and limitations

The CLI builds a fresh index on each invocation. Use small fixtures until persistence is implemented. The starter uses a Java hash map per term. It checks the smallest posting list against the other maps. This differs from a two-pointer merge over sorted IDs, which is a possible later optimization. There is no phrase search, PDF extraction, file watcher, GUI, OCR or semantic search in this first build.

| Path | Responsibility |
| --- | --- |
| src/main/java/dev/seekos/cli/SeekOsCli.java | Arguments, output, exit status |
| src/main/java/dev/seekos/search/FolderScanner.java | Traverse selected folders and read files |
| src/main/java/dev/seekos/search/TextIndex.java | Tokenization, postings, AND queries |
| src/test/java/dev/seekos | JUnit tests on temporary fixtures |
| examples | Three sample files for a reproducible demo |
| .github/workflows/ci.yml | Validation on Linux, Windows and macOS after pushing to GitHub |
| docs | Setup, prompts, project progress |

The mvnw and mvnw.cmd scripts come from the Apache Maven Wrapper 3.3.4 only-script distribution. See .mvn/wrapper/LICENSE.txt for its Apache 2.0 license. Wrapper source and usage are available at [Apache Maven Wrapper](https://maven.apache.org/wrapper/).
