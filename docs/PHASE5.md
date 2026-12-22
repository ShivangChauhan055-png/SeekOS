# Phase 5 · Desktop field guide

Use the JavaFX window to search selected local projects and study material together. To see the difference between ordinary text and a real call, compare `getOrDefault`, `method:getOrDefault` and `calls:getOrDefault`. All three use the same SQLite library.

## Run

Use a full JDK 21 matching your processor and a graphical session. Maven resolves the matching JavaFX modules and native components. The first build and first GUI launch may download dependencies. Search, indexing and fonts work locally. Use `-o` with Maven after both goals and the wrapper distribution are cached.

**MacBook Air M1** · Select a native arm64 JDK. Run these commands inside the folder containing `pom.xml`.

```sh
/usr/libexec/java_home -V
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
sh ./mvnw -v
sh ./mvnw clean verify
sh ./mvnw javafx:run
```

**Linux** · With JDK 21 and a graphical session with GTK 3 and accessible display libraries, run `sh ./mvnw clean verify` and `sh ./mvnw javafx:run`. Headless CI can run verify with no display.

**Windows PowerShell** · Select JDK 21 in JAVA_HOME and PATH first.

```powershell
java -version
.\mvnw.cmd -v
.\mvnw.cmd clean verify
.\mvnw.cmd javafx:run
```

**IntelliJ IDEA** · Open the Maven root. Set Project SDK, Maven importer and runner to 21. Choose Maven Wrapper, reload all Maven projects and run the Maven goal `javafx:run` from the Maven tool window or use the terminal. No manually configured SDK path for JavaFX is needed. The shaded `target/seekos.jar` remains a CLI. See [terminal examples](../README.md).

## First session

1. Choose **Add folder**, select a readable project and confirm the path. Avoid overlapping roots. Hidden descendants, links, dependency and build folders are skipped. A new profile starts empty. **Try demo** copies nine bundled examples into a fresh local subdirectory only on request. It registers Codeforces, Study notes and Projects and issues `binary search`.
2. Wait for **Watching 3 folders** in the demo. A blank query shows the catalog. `binary search` returns six hits including BinarySearch.java line 3 and Algorithms.pdf page 2. `deadlock type:pdf` opens page 3 here. The smaller CLI `demo/` has a different PDF.
3. Use the tabs, folder scope or Filters. Reset in Filters and press **Show results** to apply. Select Search in the sidebar to leave Recent or Starred. The current query still applies. Clear it to see all items. Results can be sorted by name or type. Default retains engine order, or open order in Recent.
4. Click a result once for preview. Double-click or press Enter to open the full reader. Use the back arrow, Close or Esc to return. Click the matching line indicator to jump back. Copy uses selected text when present. The context menu offers the complete text, path, external viewer, reveal and refresh. Reveal may open the containing directory. Desktop integration depends on OS associations.
5. For a PDF, change pages with the arrows, copy the current page text, or zoom from 50 to 300 percent. Click Fit or the current percentage to reset. A scan can have no copyable text. Reading a PDF does not run scripts. Markdown stays local and read-only with styled headings and fences.
6. Star files and open the full reader. The sidebar shows up to three of the 20 recent successful queries. The recent file list keeps 40 distinct opened paths. History can be disabled or cleared under Settings, independently from recently opened files. A committed rename creates a new identity. Old paths disappear after reconciliation. Offline roots keep their last indexed rows.
7. Right-click a folder or use Settings → Manage folders for the full path, refresh and removal. Removal asks for confirmation and deletes only the index entries and associated saved file references. Source files, including demo copies, stay on disk. Removing every root returns to the welcome screen.
8. Click the bottom-left status to pause. The watchers stop. Resume runs reconciliation. Manual refresh works while paused. In Settings the file count covers the whole index. The last update counts describe one committed batch. Status may briefly change during periodic reconciliation.

| Action | macOS | Windows and Linux |
| --- | --- | --- |
| Focus and select query | ⌘ K | Ctrl K |
| Toggle sidebar or narrow navigation | ⌘ B | Ctrl B |
| Toggle theme | ⌘ Shift L | Ctrl Shift L |
| Move through results | ↑ or ↓ | ↑ or ↓ |
| Open reader from search or results | Enter | Enter |
| Dismiss dialog, return, or clear query | Esc | Esc |
| Copy selected text | ⌘ C | Ctrl C |

## Storage, backup and recovery

| System | Default application directory |
| --- | --- |
| macOS | `~/Library/Application Support/SeekOS` |
| Windows | `%LOCALAPPDATA%\SeekOS` |
| Linux | `$XDG_DATA_HOME/seekos` or `~/.local/share/seekos` |

Set `SEEKOS_HOME` to a writable absolute directory for an isolated profile. The GUI opens `index.sqlite` there. Settings → Local database reveals the actual location. `desktop.properties` holds settings and saved paths. `desktop.lock` protects against two GUI sessions sharing a directory. An unused lock file may remain after exit. Never run another writer against the active database.

The SQLite file, sidecars, settings, paths and extracted text are **unencrypted**. Keep the directory outside Git and private. To reuse a P4 index, close all writers and readers, back up the database and any matching WAL/SHM as a consistent set, then use an isolated copy named `index.sqlite` with matching sidecar names. Preserve source paths. Prefer a SQLite backup if connections cannot be closed. Never overwrite a live profile. On failure, close the app, retain the failing copy and restore the complete backup into another empty profile. No schema change is required from P4. Older databases follow [P4 migration](PHASE4.md).

## Troubleshooting and boundaries

- **Wrong Java version or native load error** · Compare `java -version` with `mvnw -v`, OS and processor architecture. On Apple Silicon avoid mixing Rosetta and arm64 tools. Resolve dependencies online once. Check the graphics session on Linux.
- **No results** · Clear query, tab and folder filters. Check status, source permissions and the last update. A Java file with a syntax error can still match words. Java names are case-sensitive. PDF keywords must share a page. Images have no searchable text unless a text layer already exists.
- **Source unavailable** · Remount the folder or restore permission and refresh. Results use committed index data. Preview opens the current file. With monitoring paused the two can differ. Refresh after external edits.
- **Busy or invalid database** · Close other writers, check permissions and free space, then use the backup procedure. Keep the index on a local disk. For watch exhaustion reduce the number of watched subdirectories or check OS watch limits.
- **Large inputs** · Results are virtualized but the engine still returns the complete hit list. Text previews use bounded sections and normalize line endings. PDF rendering caps output resolution, which can soften extreme zoom. Parser limits reduce exposure to expensive inputs and do not guarantee a hard process memory ceiling.
- No installer, OCR, semantic search, result cache, ranking or cloud account is included.

[UI architecture](UI_ARCHITECTURE.md) · [Design](DESIGN.md) · [Test evidence](VALIDATION.md) · [Mac integration](INTEGRATION.md)
