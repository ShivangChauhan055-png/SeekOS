# SeekOS Phase 6 · MacBook M1 and IntelliJ integration

Apne existing repo mein sirf listed files update karo. ZIP ko seedha checkout ke upar extract mat karna. The ZIP contains the entire cumulative project. These instructions apply only the delta against the uploaded Phase 5 Updated release. They preserve the existing Git history, IDE settings and local data. All commands below are for you to run. No remote changes were performed.

## 1. Check your checkout

Stop SeekOS and save open editors. Start IntelliJ's Terminal in your existing project. Use the same terminal for steps 1–5. If status lists any changes, commit or separately back up your work first. Keep local database backups separate from Git.

```sh
repo="$(git rev-parse --show-toplevel)"
cd "$repo"
git status --short --branch
git remote
```

## 2. Update main and create a working branch

Proceed only with a clean working tree. If the fast-forward fails or the branch already exists, stop and inspect the local differences.

```sh
test -z "$(git status --porcelain)" &&
git switch main &&
git pull --ff-only origin main &&
git switch -c feat/phase-6-relevance
```

## 3. Select JDK 21 and verify the download separately

Use the ZIP in Downloads. If Safari expanded it, keep the `work` variable and set `src` to the extracted folder containing `pom.xml` instead of running unzip. If your Temurin 21 arm64 installation is elsewhere, set JAVA_HOME to its Contents/Home directory from the list. Check that both java and the Maven Wrapper identify Temurin 21. Check for BUILD SUCCESS before continuing.

```sh
/usr/libexec/java_home -V
export JAVA_HOME="/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home"
test -x "$JAVA_HOME/bin/java" || echo "Stop and select your installed Temurin 21 home above"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
work="$(mktemp -d)"
unzip -q "$HOME/Downloads/SeekOS_Phase6.zip" -d "$work"
src="$work/SeekOS"
(cd "$src" && sh ./mvnw -v && sh ./mvnw clean verify)
```

## 4. Compare the download with your baseline

The table at the end lists every changed path against the supplied Phase 5 Updated ZIP. The following preview uses your local checkout as the baseline. Local-only files may appear. Review differences before copying. Never delete local-only items to mirror the release.

```sh
cd "$repo"
diff -qr -x .git -x .idea -x target -x .local-data -x .DS_Store -x '*.sqlite*' -x '*.db*' "$repo" "$src"
```

A diff exit status of 1 means differences were found. Close SeekOS and stop watch commands before backing up. Keep all databases and any sidecars together outside Git. This optional backup copies the default local data folders if they exist. Also back up any custom DB location separately.

```sh
backup="$(mktemp -d "$HOME/SeekOS-backup.XXXXXX")"
if test -d "$repo/.local-data"; then ditto "$repo/.local-data" "$backup/cli"; fi
if test -d "$HOME/Library/Application Support/SeekOS"; then
  ditto "$HOME/Library/Application Support/SeekOS" "$backup/desktop"
fi
echo "$backup"
```

### Copy only the Phase 6 changes

Run this block once. It verifies the current branch, clean status, original SHA-256 hashes, path collisions and symlinks before copying. It never deletes files or copies .git, .idea, target or local data. A failed hash can indicate local edits or different line endings. Compare the flagged files with IntelliJ Compare Files, preserve your edits and manually merge the delta listed at the end if your baseline differs. Do not bypass a failed check with a force copy.

```sh
(
  set -eu
  cd "$repo"
  test "$(git branch --show-current)" = feat/phase-6-relevance
  test -z "$(git status --porcelain)"
  test -f "$src/docs/PHASE6.md"
  shasum -a 256 -c - <<'BASE'
81476290e342fb182d66d0336c6d30d8872668bbe77858fd375349fd3d9f3e66  README.md
81de398272aa46737e92dd4f6cef7f586663382058c3a483d64659b86516e086  docs/INTEGRATION.md
5ddf4b6ff2dfb2c2eefc362913b510ecf05900089aab0841e26c5071bb79f18d  docs/PROGRESS.md
d46ffeca6bc0079c8e562fb0b7dd5b4900a830a01083b37643678f7d3e10d88f  docs/VALIDATION.md
c62093121e45df339eed2f63dda96abb9fae95b832f6b9e5e71f3f02ddb04c7c  pom.xml
62d61c0721882fc2b4c87f5ebc23b53b262168b009d4f1d4419dc58415633167  src/main/java/dev/seekos/cli/SeekOsCli.java
04dc777e284944fdd648d703ad72c816970b19a1185c0161d3114040eedfe39a  src/main/java/dev/seekos/desktop/Controller.java
22e57995a71f5838ba4a520c0c2fe62ab555a47259c180aeb6ea9607501407fa  src/main/java/dev/seekos/desktop/Dialogs.java
705392296f766395d719e785a32a2dc2d3eb7512ebfceeda3ba79cb0dee4ec6d  src/main/java/dev/seekos/desktop/Monitor.java
80bf07b10748266a1fc6b48b90813d1ae6f559424eb484419bb0f910be64ca64  src/main/java/dev/seekos/desktop/Results.java
f9cc6c22bbc18a97cde79af9b4557f3ae979b97c7f8ddd0606342e3f4beebbf5  src/main/java/dev/seekos/desktop/SearchView.java
4dd85e0e655feba759ad12d747ab8aa725a7d88d468ceb5d8bbdddc419a5eaee  src/main/java/dev/seekos/storage/FolderRefresh.java
59b233e3c309b078cef3867b79dfd1bbbe585c7cfe10e9fe1aaf8b0135900cbf  src/main/java/dev/seekos/storage/WorkspaceIndex.java
7e95a448104eb341fc6bc9498fbca9e0f4f57e5adbe6a4fe62a10f9e0bad4ed6  src/main/java/dev/seekos/watch/IndexingService.java
5abc9df00ffe605848e8070a9df7286b235858acdb098fa0582eb0790c571d7b  src/main/resources/desktop/seekos.css
BASE
  cat > "$work/added.txt" <<'ADDED'
docs/BENCHMARKS.md
docs/INTEGRATION_PHASE5.md
docs/PHASE6.md
docs/benchmarks/1000-run.txt
docs/benchmarks/1000-samples.csv
docs/benchmarks/1000-summary.csv
docs/benchmarks/5000-run.txt
docs/benchmarks/5000-samples.csv
docs/benchmarks/5000-summary.csv
docs/images/Performance-Dark.png
docs/images/Performance-Light.png
src/main/java/dev/seekos/desktop/Dashboard.java
src/main/java/dev/seekos/desktop/Performance.java
src/main/java/dev/seekos/search/LatencyWindow.java
src/main/java/dev/seekos/search/Relevance.java
src/main/java/dev/seekos/storage/ResultCache.java
src/test/java/dev/seekos/benchmark/SearchBenchmark.java
src/test/java/dev/seekos/benchmark/SearchBenchmarkTest.java
src/test/java/dev/seekos/cli/RelevanceJarIT.java
src/test/java/dev/seekos/desktop/PerformanceTest.java
src/test/java/dev/seekos/search/RelevanceTest.java
src/test/java/dev/seekos/storage/CachePublicationTest.java
src/test/java/dev/seekos/storage/ResultCacheTest.java
ADDED
  cat > "$work/modified.txt" <<'MODIFIED'
README.md
docs/INTEGRATION.md
docs/PROGRESS.md
docs/VALIDATION.md
pom.xml
src/main/java/dev/seekos/cli/SeekOsCli.java
src/main/java/dev/seekos/desktop/Controller.java
src/main/java/dev/seekos/desktop/Dialogs.java
src/main/java/dev/seekos/desktop/Monitor.java
src/main/java/dev/seekos/desktop/Results.java
src/main/java/dev/seekos/desktop/SearchView.java
src/main/java/dev/seekos/storage/FolderRefresh.java
src/main/java/dev/seekos/storage/WorkspaceIndex.java
src/main/java/dev/seekos/watch/IndexingService.java
src/main/resources/desktop/seekos.css
MODIFIED
  while IFS= read -r rel; do
    if test -e "$rel" || test -L "$rel"; then
      echo "Already exists. Check $rel"
      exit 1
    fi
  done < "$work/added.txt"
  cat "$work/modified.txt" "$work/added.txt" > "$work/changes.txt"
  while IFS= read -r rel; do
    test -f "$src/$rel"
    item="$rel"
    while test "$item" != .; do
      if test -L "$item" || test -L "$src/$item"; then
        echo "Check symlink $item"
        exit 1
      fi
      item="$(dirname "$item")"
    done
  done < "$work/changes.txt"
  while IFS= read -r rel; do
    mkdir -p "$(dirname "$rel")"
    cp "$src/$rel" "$rel"
  done < "$work/changes.txt"
  git status --short
  git diff --stat
)
```

## 5. IntelliJ and Mac smoke test

Use Project Structure → SDK → Temurin 21 (arm64). In Settings → Build Tools → Maven select the wrapper and set importer and runner JDK to 21. Reload All Maven Projects. Run from the same terminal.

```sh
cd "$repo"
java -version
sh ./mvnw -v
sh ./mvnw clean verify
java -jar target/seekos.jar examples "binary search"
db="$work/demo.sqlite"
java -jar target/seekos.jar index examples --db "$db"
java -jar target/seekos.jar search "binary search" --db "$db"
java -jar target/seekos.jar search "binary search" --db "$db" --sort relevance
```

Expect 117 Surefire and 8 Failsafe tests. Both commands using the examples database should find Algorithms.txt line 1. This is different from the nine-file desktop demo. Maven needs dependencies on first use. Indexing and searches operate locally.

## 6. Try the desktop in a disposable profile

```sh
mkdir -p "$work/Live Test"
printf 'live="%s"\n' "$work/Live Test"
SEEKOS_HOME="$work/desktop" sh ./mvnw javafx:run
```

1. In Settings → Indexing → Performance check the empty state. Choose Try demo and wait for 3 folders and 9 files. Search `binary search` for 6 matches (3 Java, 1 PDF, 2 Notes). Expect BinarySearch.java line 3 first, then select Algorithms.pdf for page 2.
2. Check `getOrDefault` (3), `calls:getOrDefault` (2), `method:getOrDefault` (1), `uses:HashMap calls:getOrDefault` (2) and `deadlock type:pdf` (Algorithms.pdf page 3). Check File name, File type, Default and Relevance. Star a file and check Recent after opening a demo file. Check Command+K, Escape, preview zoom, Retina text and both themes at different window sizes.
3. Alternate two queries and return to the first. Check hit count and rolling latency. Reset metrics should keep entries, Clear cache should keep counters and library contents. Disable history and check the cache turns off. Re-enable it.
4. Use Add folder for the printed Live Test path. In a second Terminal paste the printed `live="..."` assignment. Run the following **one line at a time** in that disposable folder only. Search `liveprobe` twice after creation. Check the new preview, filename and final zero matches after each operation. Wait for the watcher between operations. Pause, create another test file and resume to check reconciliation.

```sh
test -d "$live" && printf 'liveprobe first\n' > "$live/Probe.txt"
test -f "$live/Probe.txt" && printf 'liveprobe edited\n' > "$live/Probe.txt"
test -f "$live/Probe.txt" && mv -n "$live/Probe.txt" "$live/After.txt"
test -f "$live/After.txt" && rm -i "$live/After.txt"
```

Quit normally, then rerun the launch command with the same temporary profile. Verify persistence and session-only counters. Quit again before benchmarking. Leaving the subshell or closing the app does not remove the temporary files. Retain your backup separately.

## 7. Measure locally

Run from the verified checkout. Use the same shell where work was set. Use a new output directory for each run.

```sh
(
  set -e
  out="$(mktemp -d)"
  echo "$out"
  for n in 1000 5000; do
    java -Xmx512m -cp target/test-classes:target/seekos.jar dev.seekos.benchmark.SearchBenchmark "$n" "$out"
  done
)
```

Compare only equivalent workloads. See docs/BENCHMARKS.md for the Linux evidence, interpretation and raw results. A first search after clearing the Java cache can still use the OS page cache.

## 8. Windows PowerShell

Use Temurin 21 on PATH in the extracted SeekOS folder. Check each command succeeds. Close the app before running the benchmark.

```powershell
java -version
.\mvnw.cmd -v
.\mvnw.cmd clean verify
if ($LASTEXITCODE -ne 0) { throw "Build failed" }
$work = Join-Path $env:TEMP ([guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path $work | Out-Null
$db = Join-Path $work "demo.sqlite"
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar index examples --db $db
java -jar target/seekos.jar search "binary search" --db $db --sort relevance
$oldHome = $env:SEEKOS_HOME
try {
    $env:SEEKOS_HOME = Join-Path $work "desktop"
    .\mvnw.cmd javafx:run
} finally { $env:SEEKOS_HOME = $oldHome }
foreach ($n in 1000,5000) {
    java -Xmx512m -cp "target\test-classes;target\seekos.jar" dev.seekos.benchmark.SearchBenchmark $n $work
    if ($LASTEXITCODE -ne 0) { throw "Benchmark failed" }
}
```

## 9. Review and prepare a PR

Use the original zsh terminal after the copy. Verify all paths match the manifest and no profiles, build outputs, IDE settings or new secrets are staged. This stage command targets only the listed delta. Review the diff before deciding to commit.

```sh
cd "$repo"
git status --short
git diff --check
git add --pathspec-from-file="$work/changes.txt"
git diff --cached --check
git diff --cached --stat
git diff --cached
```

Suggested local commit after approval of the staged changes

```sh
git commit -m "Add deterministic search ranking, bounded result caching and local performance metrics" -m "Preserve CLI defaults and SQLite v2. Verify cache invalidation and include reproducible scan and index benchmarks."
```

**PR title** · Rank eligible results and measure local search performance

**PR description**

- Add deterministic desktop relevance and opt-in indexed CLI sorting.
- Cache immutable hits with post-commit invalidation, privacy controls and stale-request protection.
- Show local session metrics in both themes. Include Java 21 regression coverage and synthetic search measurements.
- Linux validation passed 125 tests plus JavaFX smoke checks and 1k/5k parity runs. Add your Mac observations here. Confirm the existing CI matrix before merging. Installer work stays in Phase 7.

Use your normal private repo process to publish the branch and open a PR against main after review. No push, remote build or release was performed for this handoff.

## 10. Exact delta against SeekOS_Phase5_Updated.zip

All paths are relative to the SeekOS root. The archive has 133 regular files. The prior integration guide survives as docs/INTEGRATION_PHASE5.md. Wrapper files, hidden configuration, workflow, demos, fonts, licenses and original tests remain intact.

### Modified (15)

```text
README.md
docs/INTEGRATION.md
docs/PROGRESS.md
docs/VALIDATION.md
pom.xml
src/main/java/dev/seekos/cli/SeekOsCli.java
src/main/java/dev/seekos/desktop/Controller.java
src/main/java/dev/seekos/desktop/Dialogs.java
src/main/java/dev/seekos/desktop/Monitor.java
src/main/java/dev/seekos/desktop/Results.java
src/main/java/dev/seekos/desktop/SearchView.java
src/main/java/dev/seekos/storage/FolderRefresh.java
src/main/java/dev/seekos/storage/WorkspaceIndex.java
src/main/java/dev/seekos/watch/IndexingService.java
src/main/resources/desktop/seekos.css
```

### Added (23)

```text
docs/BENCHMARKS.md
docs/INTEGRATION_PHASE5.md
docs/PHASE6.md
docs/benchmarks/1000-run.txt
docs/benchmarks/1000-samples.csv
docs/benchmarks/1000-summary.csv
docs/benchmarks/5000-run.txt
docs/benchmarks/5000-samples.csv
docs/benchmarks/5000-summary.csv
docs/images/Performance-Dark.png
docs/images/Performance-Light.png
src/main/java/dev/seekos/desktop/Dashboard.java
src/main/java/dev/seekos/desktop/Performance.java
src/main/java/dev/seekos/search/LatencyWindow.java
src/main/java/dev/seekos/search/Relevance.java
src/main/java/dev/seekos/storage/ResultCache.java
src/test/java/dev/seekos/benchmark/SearchBenchmark.java
src/test/java/dev/seekos/benchmark/SearchBenchmarkTest.java
src/test/java/dev/seekos/cli/RelevanceJarIT.java
src/test/java/dev/seekos/desktop/PerformanceTest.java
src/test/java/dev/seekos/search/RelevanceTest.java
src/test/java/dev/seekos/storage/CachePublicationTest.java
src/test/java/dev/seekos/storage/ResultCacheTest.java
```

### Deleted (0)

None.
