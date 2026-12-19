# Phase 3 handoff · local Git and IntelliJ

## Delta against the uploaded Phase 2 ZIP

**Modified (7)**

```text
README.md
docs/PROGRESS.md
pom.xml
src/main/java/dev/seekos/cli/SeekOsCli.java
src/main/java/dev/seekos/search/FolderScanner.java
src/main/java/dev/seekos/storage/FolderRefresh.java
src/main/java/dev/seekos/storage/SqliteIndexStore.java
```

**Added (18)**

```text
docs/INTEGRATION.md
docs/PHASE3.md
docs/VALIDATION.md
src/main/java/dev/seekos/indexing/FilePipeline.java
src/main/java/dev/seekos/indexing/IndexingConfig.java
src/main/java/dev/seekos/indexing/IndexingStats.java
src/main/java/dev/seekos/indexing/IndexingTask.java
src/main/java/dev/seekos/storage/DatabaseWriter.java
src/main/java/dev/seekos/watch/DirectoryWatcher.java
src/main/java/dev/seekos/watch/EventBuffer.java
src/main/java/dev/seekos/watch/IndexingService.java
src/test/java/dev/seekos/cli/WatchCommandTest.java
src/test/java/dev/seekos/cli/WatchJarIT.java
src/test/java/dev/seekos/indexing/FilePipelineTest.java
src/test/java/dev/seekos/storage/DatabaseWriterTest.java
src/test/java/dev/seekos/watch/EventBufferTest.java
src/test/java/dev/seekos/watch/IndexingServiceTest.java
tools/benchmark.py
```

**Deleted (0)**

The wrapper, hidden configuration, CI matrix, original examples, four original test classes and earlier phase guides are preserved. This is a cumulative project. A second source ZIP is unnecessary.

## Safe Mac integration

1. Keep your private repository open in IntelliJ. Stop the watcher if running. Use IntelliJ's terminal from the existing repository root. Save editor changes first. Run the next block in the same terminal. It sets up a separate disposable extraction and tests it before you touch the checkout. If Safari expanded the archive already, set src to that extracted folder containing pom.xml and skip the unzip lines.

```sh
repo="$(git rev-parse --show-toplevel)"
cd "$repo"
git status --short
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
work="$(mktemp -d)"
unzip "$HOME/Downloads/SeekOS_Phase3.zip" -d "$work"
src="$work/SeekOS"
(cd "$src" && sh ./mvnw clean verify)
```

2. Check for BUILD SUCCESS. If your original working tree has changes, commit or separately back up your own work before continuing. The guarded block below checks the seven modified files against the supplied P2 versions and stops on new-file collisions. It copies only this release's changed and new files. It never copies the test build, .git, .idea or private databases. Run it once in the same terminal. A different source hash may indicate a local edit or line-ending difference. In that case compare the affected files manually using IntelliJ's Compare Files and merge your local changes.

```sh
(
  set -eu
  cd "$repo"
  test -f "$src/docs/PHASE3.md"
  test -z "$(git status --porcelain)" || { echo "Working tree has changes. Stopping."; exit 1; }
  shasum -a 256 -c - <<'BASE'
c2f399556cc7938f6aa507a89edda4d6480bab6d1206c87fde40d4b07cfeb302  README.md
f00d40ecdf0fe93122a51137d7bd18152b2b613552b31a6fda3c875b0d5d7ba4  docs/PROGRESS.md
b1f1aac78ecab88bb19469e1c5e697d490b01ea3e61295e36682fe587ac77044  pom.xml
d4815513d201ce31bcefa9f3f202e8164f293028b63dcaac6313ba8ddad0ba9f  src/main/java/dev/seekos/cli/SeekOsCli.java
844af52a4c70c0d13b72216ac29b9e205bb24ad3446385fdfd527a95a8414d74  src/main/java/dev/seekos/search/FolderScanner.java
97dbcc244983284aa36de40172490ca2cff66f2789d6d90ad227a911eafb2b09  src/main/java/dev/seekos/storage/FolderRefresh.java
9e07475c7e06d03368fb03e76e9f14b89b15264039b268d43722a1e8c998236f  src/main/java/dev/seekos/storage/SqliteIndexStore.java
BASE
  cat > "$work/added.txt" <<'ADDED'
docs/INTEGRATION.md
docs/PHASE3.md
docs/VALIDATION.md
src/main/java/dev/seekos/indexing/FilePipeline.java
src/main/java/dev/seekos/indexing/IndexingConfig.java
src/main/java/dev/seekos/indexing/IndexingStats.java
src/main/java/dev/seekos/indexing/IndexingTask.java
src/main/java/dev/seekos/storage/DatabaseWriter.java
src/main/java/dev/seekos/watch/DirectoryWatcher.java
src/main/java/dev/seekos/watch/EventBuffer.java
src/main/java/dev/seekos/watch/IndexingService.java
src/test/java/dev/seekos/cli/WatchCommandTest.java
src/test/java/dev/seekos/cli/WatchJarIT.java
src/test/java/dev/seekos/indexing/FilePipelineTest.java
src/test/java/dev/seekos/storage/DatabaseWriterTest.java
src/test/java/dev/seekos/watch/EventBufferTest.java
src/test/java/dev/seekos/watch/IndexingServiceTest.java
tools/benchmark.py
ADDED
  cat > "$work/modified.txt" <<'MODIFIED'
README.md
docs/PROGRESS.md
pom.xml
src/main/java/dev/seekos/cli/SeekOsCli.java
src/main/java/dev/seekos/search/FolderScanner.java
src/main/java/dev/seekos/storage/FolderRefresh.java
src/main/java/dev/seekos/storage/SqliteIndexStore.java
MODIFIED
  while IFS= read -r rel; do
    if test -e "$rel" || test -L "$rel"; then
      echo "New file already exists. Stopping."
      exit 1
    fi
  done < "$work/added.txt"
  git switch -c feat/phase3-background-indexing
  cat "$work/modified.txt" "$work/added.txt" > "$work/changes.txt"
  while IFS= read -r rel; do
    mkdir -p "$(dirname "$rel")"
    cp "$src/$rel" "$rel"
  done < "$work/changes.txt"
  git status --short
  git diff --stat
  sh ./mvnw clean verify
)
```

3. Reload Maven in your existing IntelliJ window. Select Temurin 21 for Project SDK and the Maven runner. The original repository and IntelliJ settings stay in place. Verify the [two-terminal demo](VALIDATION.md). Then review and stage only the named files. Keep the same terminal session so the variables still exist.

```sh
cd "$repo"
git branch --show-current
git add --pathspec-from-file="$work/changes.txt"
git diff --cached --check
git diff --cached --stat
git diff --cached
```

4. If the diff is correct, create the local commit. These instructions perform no push or remote PR creation.

```sh
git commit -m "feat(index): add bounded background indexing and recursive file monitoring" \
  -m "Stage concurrent parse results for atomic SQLite updates, reconcile missed changes, and verify the watcher across JVMs."
```

## Suggested pull request

**Title** · Add concurrent indexing and recursive watch mode to SeekOS

**Description**

- Introduces configurable Java 21 file workers, bounded task and result queues and a single SQLite writer with private staging tables.
- Adds recursive watch mode with debounce, event coalescing, generation checks, startup and periodic repair, status counters and bounded shutdown.
- Keeps the one-shot and persistent CLI modes, four-table schema, custom AND search and stable first-line results.
- Verifies 50 tests on Linux, including the original 25, plus a live create/edit/delete/restart demo and matching postings at three worker counts.
- Requests macOS arm64 and Windows CI confirmation. Event timing depends on the filesystem provider. In-flight work may require restart reconciliation.

The existing branch history stays intact. No reinitialization, repository recreation or force push is involved.
