# SeekOS

SeekOS is a local search engine for UTF-8 notes and source files. Phase 2 adds a persistent SQLite index and explicit refreshes to the Java 21 CLI. The original one-shot mode still works.

[Architecture, schema and Hinglish notes](docs/PHASE2.md) · [Verification and progress](docs/PROGRESS.md) · [Original setup](docs/SETUP.md) · [Build prompts](docs/ASTRA_PROMPTS.md)

## Build and run on a Mac

Extract the ZIP into a fresh directory outside your Git checkout. If Safari already extracted it, open Terminal in the folder containing `pom.xml` and start at the exports. Otherwise run these commands assuming the ZIP is in Downloads.

```sh
work="$(mktemp -d)"
unzip "$HOME/Downloads/SeekOS_Phase2.zip" -d "$work"
cd "$work/SeekOS"
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
sh ./mvnw -v
sh ./mvnw clean verify

java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar examples "getOrDefault"
java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
java -jar target/seekos.jar search "binary search" --db .local-data/demo.sqlite
java -jar target/seekos.jar search "getOrDefault" --db .local-data/demo.sqlite
java -jar target/seekos.jar search "deadlock" --db .local-data/demo.sqlite
java -jar target/seekos.jar index examples --db .local-data/demo.sqlite
```

This is a temporary test copy. To keep the changes, compare the files listed in [Progress](docs/PROGRESS.md) with your private checkout before copying them to a working branch. Keep your existing `.git`. In IntelliJ open the copy containing `pom.xml`, choose JDK 21 for the project and Maven runner, then reload Maven.

**Linux** · From the project root with JDK 21 on PATH, start at `sh ./mvnw -v` above.

**Windows PowerShell** · From the project root use `.\mvnw.cmd clean verify`, then use the same `java -jar` commands. Quote paths containing spaces.

Maven Wrapper downloads Maven 3.9.11 and dependencies on first use. A first build needs network access. Once built, the executable JAR includes SQLite JDBC and its native libraries. Indexing and searching are offline. A separate database server, SQLite CLI and manual classpath setup are unnecessary. The native driver requires a usable temporary directory.

## Check the results

- A clean build runs 22 Surefire tests and 3 Failsafe tests. The integration tests start new JVMs against the packaged JAR.
- The one-shot commands report 3 indexed, 0 skipped and 1 match each. The two results are `Algorithms.txt:1` and `Frequency.java:7`.
- A fresh demo database starts with `New 3 | Changed 0 | Skipped 0 | Unchanged 0 | Deleted 0 | folder-1`.
- Persistent queries return one match each, in order, at `Algorithms.txt:1`, `Frequency.java:7` and `OS.txt:1`.
- A repeat refresh reports `New 0 | Changed 0 | Skipped 0 | Unchanged 3 | Deleted 0 | folder-1`.

## How to use it

| Command after `java -jar target/seekos.jar` | What happens |
| --- | --- |
| `<folder> "words"` | Walk one folder, search in RAM and exit. No database. |
| `index "<folder>" --db "<database>"` | Create missing DB parents, register or refresh this root in one transaction and print counts. |
| `search "words" --db "<database>"` | Read the committed postings across all registered roots. A missing database returns an error. |

Use the same DB path for another `index` command to add another folder. Each index summary gives a label such as `folder-2`. With several registered folders, hits use these labels as virtual prefixes to distinguish identical relative paths. The label is not part of the real filename. Overlapping selected roots are independent. Results are sorted by displayed path.

### Search and refresh rules

- Whole tokens use Unicode letters, marks, numbers and underscores with locale-independent lowercase. AND requires all distinct terms in the same file. They may be on different lines. The earliest matching line among the terms is displayed. Quotes group shell arguments. They do not enable phrase search.
- Only explicitly selected folders are walked. UTF-8 TXT, MD and Java files up to and including 2 MiB are eligible. Java files are plain text, including comments. SeekOS never executes indexed code.
- Hidden dot descendants, build, target, node_modules, out, symbolic links, unsupported formats, the selected database and its sidecars are ignored. Unreadable, oversized or invalid UTF-8 candidates count as skipped. A skipped candidate keeps its last good entry, so it may show a stale match. A failed folder traversal cancels the refresh.
- Every explicit refresh hashes eligible file bytes. Only new or changed content gets tokenized and written to postings. A timestamp-only change updates metadata. Renaming a file within a root appears as one deletion and one addition. A missing root keeps the previous index. A successfully scanned empty root clears its previous files.
- Search sees the last commit until you run `index` again. No background watcher, UI, ranking, structured code queries, PDFs, OCR or semantic search. Phase 3 is planned separately.
- Exit codes are 0 for success including zero matches, 1 for storage or folder errors, and 2 for invalid arguments. The legacy two-argument syntax remains valid even for folders named `index` or `search`.

## Privacy and reset

Use a dedicated local database, ideally outside the source tree. The unencrypted file contains absolute root paths, relative names, metadata, term vocabulary and line references. Avoid indexing secrets. Keep the database, its sidecars and private search output out of Git and screenshots. Share only synthetic fixtures.

To remove **all** indexed data for a database, close SeekOS and any SQLite viewers, then remove that dedicated database and any matching `-journal`, `-wal`, `-shm` files. For the generated demo only, from the project root after checking the names, use the following interactive command. Confirm only your disposable index files.

```sh
rm -i .local-data/demo.sqlite
```

Source files stay in place. Re-index to recreate the database. To drop just one root in this phase, rebuild a fresh DB from the roots you want to keep. There is no per-root removal command. A busy database or a failed write returns an error. Close competing writers and retry. Keep the old DB if its schema is unsupported and start a separate one.

## Project support

The original GitHub Actions workflow runs the wrapper on Linux, Windows and macOS. The [Phase 2 verification record](docs/PROGRESS.md) distinguishes tests executed here from configured jobs. The original setup guide describes the eight-test Phase 1 baseline.

The mvnw and mvnw.cmd scripts come from the Apache Maven Wrapper 3.3.4 only-script distribution. See .mvn/wrapper/LICENSE.txt for its Apache 2.0 license. Wrapper source and usage are available at [Apache Maven Wrapper](https://maven.apache.org/wrapper/).
