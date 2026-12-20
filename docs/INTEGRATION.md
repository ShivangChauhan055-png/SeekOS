# SeekOS Phase 4 · MacBook M1 and IntelliJ integration

Use the existing private repository. The ZIP contains the entire cumulative project. These instructions apply only the delta against the uploaded Phase 3 release. They preserve the existing Git history, IDE settings and local data. All commands below are for you to run. No remote changes were performed.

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
git switch -c feat/phase-4-code-pdf-search
```

## 3. Select JDK 21 and verify the download separately

Use the ZIP in Downloads. If Safari expanded it, keep the `work` variable and set `src` to the extracted folder containing `pom.xml` instead of running unzip. Ensure the output identifies Java 21. Check for BUILD SUCCESS before continuing.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
work="$(mktemp -d)"
unzip -q "$HOME/Downloads/SeekOS_Phase4.zip" -d "$work"
src="$work/SeekOS"
(cd "$src" && sh ./mvnw -v && sh ./mvnw clean verify)
```

## 4. Copy only the Phase 4 changes

Run this block once. It verifies the current branch, clean status, original SHA-256 hashes, path collisions and symlinks before copying. It never deletes files or copies .git, .idea, target or local data. A failed hash can indicate local edits or different line endings. Compare the flagged files with IntelliJ Compare Files, preserve your edits and manually merge the delta listed at the end if your baseline differs. Do not bypass a failed check with a force copy.

```sh
(
  set -eu
  cd "$repo"
  test "$(git branch --show-current)" = feat/phase-4-code-pdf-search
  test -z "$(git status --porcelain)"
  test -f "$src/docs/PHASE4.md"
  shasum -a 256 -c - <<'BASE'
24b6b47c47dccdb49d8fd1c773c4b085287c572a6bda75a4451be5cc124faf86  README.md
7ab03bf43b3bd65930bb111e124a3398ae3e19e9421a4ffef12b6f23af4027bb  docs/INTEGRATION.md
f64264519987a0524edd1e63118f442e7df62b2dcccada897f78b35e66ecd7cd  docs/PROGRESS.md
dca141f9dfca6907d1ac50b74f7441a603b70a88b457af8a92785f858e1fba4e  docs/VALIDATION.md
9b3c852751e0b37112c615496a7c228648ded18805cba65cb24552dd36785853  pom.xml
7ed4f862766d13eb744940ae8ba5fef6b4cf8febde65abf54dc5e3349b96e492  src/main/java/dev/seekos/cli/SeekOsCli.java
267a2bdd3103ff8c2512a42ffff67ded07cc970d948b3e952ce2fd7bfacb7404  src/main/java/dev/seekos/indexing/FilePipeline.java
e1482aed161a8f84696adbd1ef89c2e0af2b1098edf62fbdd89c2c736ab43620  src/main/java/dev/seekos/indexing/IndexingStats.java
bc3dea56a212dc27cecc6a1db046f0709f39247d642564886fec001a5628dfb6  src/main/java/dev/seekos/indexing/IndexingTask.java
8b4a398d53ac2b6d638f3b14d6bff7fd033121be697b217de7fd46109e6a7f4c  src/main/java/dev/seekos/search/FolderScanner.java
dd0932b1c20f7532cbfb1bef07b1ff51ee175b6efe5c5753c0745368f7e0c287  src/main/java/dev/seekos/search/TextIndex.java
f80eaf45636df123436a396de911022f06d4ada4fea1dc6b382a268b43dfccc1  src/main/java/dev/seekos/search/Tokenizer.java
807494e80abaa6a582cf0f1dd53d6c0c278169198592f0c8a7edece3722e6691  src/main/java/dev/seekos/storage/FolderRefresh.java
a04704574fde6bdb34a9440b16b51836f9e2e53681c67a07b0649810a3717d3d  src/main/java/dev/seekos/storage/IndexSchema.java
d4a342363fdd74c53948ebb7fc7737c225bc6390a3adf10a9f19b1c5a20852fb  src/main/java/dev/seekos/storage/IndexStore.java
64cd2053ea7a26e344388a2bf13b6d81f53049f024a19ab73115f46b2931aeb8  src/main/java/dev/seekos/storage/SqliteIndexStore.java
0b8bba9af5099edeca0b47aca21bf053d9a4392ec67c53cd0cd69055d702beb0  src/main/java/dev/seekos/watch/IndexingService.java
BASE
  cat > "$work/added.txt" <<'ADDED'
demo/CS-Notes.pdf
demo/Checklist.txt
demo/NotesOnly.java
demo/Revision.md
demo/Student.java
docs/PHASE4.md
src/main/java/dev/seekos/extract/DocumentData.java
src/main/java/dev/seekos/extract/JavaAnalyzer.java
src/main/java/dev/seekos/extract/PdfAnalyzer.java
src/main/java/dev/seekos/extract/PdfLimits.java
src/main/java/dev/seekos/search/SearchQuery.java
src/main/java/dev/seekos/search/SearchResult.java
src/main/java/dev/seekos/storage/DocumentStage.java
src/main/java/dev/seekos/storage/IndexedSearch.java
src/test/java/dev/seekos/cli/Phase4JarIT.java
src/test/java/dev/seekos/extract/JavaAnalyzerTest.java
src/test/java/dev/seekos/search/SearchQueryTest.java
src/test/java/dev/seekos/storage/CodeSearchTest.java
src/test/java/dev/seekos/storage/PdfSearchTest.java
ADDED
  cat > "$work/modified.txt" <<'MODIFIED'
README.md
docs/INTEGRATION.md
docs/PROGRESS.md
docs/VALIDATION.md
pom.xml
src/main/java/dev/seekos/cli/SeekOsCli.java
src/main/java/dev/seekos/indexing/FilePipeline.java
src/main/java/dev/seekos/indexing/IndexingStats.java
src/main/java/dev/seekos/indexing/IndexingTask.java
src/main/java/dev/seekos/search/FolderScanner.java
src/main/java/dev/seekos/search/TextIndex.java
src/main/java/dev/seekos/search/Tokenizer.java
src/main/java/dev/seekos/storage/FolderRefresh.java
src/main/java/dev/seekos/storage/IndexSchema.java
src/main/java/dev/seekos/storage/IndexStore.java
src/main/java/dev/seekos/storage/SqliteIndexStore.java
src/main/java/dev/seekos/watch/IndexingService.java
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

## 5. Reload IntelliJ and test the merged source

Keep the existing project open. Under File → Project Structure → Project choose Temurin 21. Under Settings → Build Tools → Maven select the wrapper and choose JDK 21 for the Maven runner and importer. Reload All Maven Projects. Confirm Java 21 in both version outputs and 70 Surefire plus 6 Failsafe passes.

```sh
cd "$repo"
java -version
sh ./mvnw -v
sh ./mvnw clean verify
db="$work/demo.sqlite"
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar index demo --db "$db"
java -jar target/seekos.jar search "getOrDefault" --db "$db"
java -jar target/seekos.jar search "method:getOrDefault" --db "$db"
java -jar target/seekos.jar search "uses:HashMap calls:getOrDefault" --db "$db"
java -jar target/seekos.jar search "deadlock type:pdf" --db "$db"
java -jar target/seekos.jar search "deadlock binary type:pdf" --db "$db"
```

Expect Algorithms.txt line 1, five new demo files, two plain matches, a declaration at NotesOnly.java line 4, a combined hit at Student.java lines 6 and 14, pages 1 and 4, then zero cross-page hits. The temporary database keeps your real index separate.

For a real P3 database, stop all writers and make a consistent backup before upgrading. Re-run `index` or `watch` against every original root and the original DB path. Schema v2 is forward-only. Retain a v1 backup if you need the old JAR.

## 6. Test the watcher with two terminals

In terminal 1, from the repository root, run the following block. Copy the printed `live=...` line to terminal 2. Wait for WATCHING before each group of searches.

```sh
live="$(mktemp -d)"
mkdir "$live/demo"
printf 'live="%s"\n' "$live"
java -jar target/seekos.jar watch "$live/demo" --db "$live/data/demo.sqlite" --threads 4 --queue-size 100 --debounce-ms 400
```

In terminal 2 open the same project root, paste the printed assignment, then run these commands in groups. The sample operations affect only disposable copies.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
test -d "$live/demo" && cd "$(git rev-parse --show-toplevel)"
watchdb="$live/data/demo.sqlite"
printf 'class Graph { PriorityQueue q; }\n' > "$live/demo/Graph.java"
cp demo/CS-Notes.pdf "$live/demo/Revision.pdf"
```

After a committed WATCHING summary, expect Graph.java line 1 and Revision.pdf pages 1 and 4.

```sh
java -jar target/seekos.jar search "uses:PriorityQueue" --db "$watchdb"
java -jar target/seekos.jar search "deadlock type:pdf" --db "$watchdb"
printf 'class Graph { HashMap m; }\n' > "$live/demo/Graph.java"
mv "$live/demo/Revision.pdf" "$live/demo/OS.pdf"
```

After the next update, expect one hit, zero hits and two pages under OS.pdf. Move both files out of the watched tree to test removal.

```sh
java -jar target/seekos.jar search "uses:HashMap" --db "$watchdb"
java -jar target/seekos.jar search "uses:PriorityQueue" --db "$watchdb"
java -jar target/seekos.jar search "deadlock type:pdf" --db "$watchdb"
mv "$live/demo/Graph.java" "$live/demo/OS.pdf" "$live/"
```

After WATCHING, both commands below should return Matches 0. Press Ctrl+C in terminal 1. Run its watch command again with the same `live` path, wait for WATCHING and repeat both searches. Press Ctrl+C again.

```sh
java -jar target/seekos.jar search "uses:HashMap" --db "$watchdb"
java -jar target/seekos.jar search "deadlock type:pdf" --db "$watchdb"
```

## 7. Review and commit in terminal 1

Confirm the branch and the exact staged delta. Press q to exit the diff viewer. If any check fails, resolve it before committing.

```sh
cd "$repo"
git status --short --branch
git diff --check
git add --pathspec-from-file="$work/changes.txt"
git diff --cached --check
git diff --cached --stat
git diff --cached
```

```sh
git commit -m "feat(search): add Java AST filters and page-level PDF indexing" -m "Migrate SQLite indexes, preserve text fallback and integrate structured search with the existing watcher."
git status --short --branch
```

## 8. Publish the branch and open a pull request when ready

The following commands perform remote actions only when you run them. Use the GitHub CLI if installed and authenticated. Otherwise push with Git, choose Compare & pull request on GitHub, set base `main` and use the title and description below.

```sh
git push -u origin feat/phase-4-code-pdf-search
gh pr create --base main --head feat/phase-4-code-pdf-search --title "Add Java syntax filters and PDF page search to SeekOS" --body "Adds JavaParser and PDFBox to the existing worker pipeline. Extends the custom SQLite index with transactional v1-to-v2 migration and reanalysis of unchanged Java sources. Supports exact symbol filters, same-page PDF AND queries and persisted previews. Includes 26 new tests, a five-file demo and integration documentation. Linux verification passed 76 tests. Please review the cross-platform checks before merge."
gh pr checks --watch
```

## 9. Merge after CI and review

Confirm the Linux, Windows and macOS jobs actually ran and succeeded. Resolve any failures and wait for required approvals. Then use Merge pull request in the browser or the first command below if the repository permits merge commits. After merging, update your existing local main.

```sh
gh pr merge --merge
git switch main
git pull --ff-only origin main
git status --short --branch
```

## Full delta against the uploaded Phase 3 ZIP

**Added (19)**

```text
demo/CS-Notes.pdf
demo/Checklist.txt
demo/NotesOnly.java
demo/Revision.md
demo/Student.java
docs/PHASE4.md
src/main/java/dev/seekos/extract/DocumentData.java
src/main/java/dev/seekos/extract/JavaAnalyzer.java
src/main/java/dev/seekos/extract/PdfAnalyzer.java
src/main/java/dev/seekos/extract/PdfLimits.java
src/main/java/dev/seekos/search/SearchQuery.java
src/main/java/dev/seekos/search/SearchResult.java
src/main/java/dev/seekos/storage/DocumentStage.java
src/main/java/dev/seekos/storage/IndexedSearch.java
src/test/java/dev/seekos/cli/Phase4JarIT.java
src/test/java/dev/seekos/extract/JavaAnalyzerTest.java
src/test/java/dev/seekos/search/SearchQueryTest.java
src/test/java/dev/seekos/storage/CodeSearchTest.java
src/test/java/dev/seekos/storage/PdfSearchTest.java
```

**Modified (17)**

```text
README.md
docs/INTEGRATION.md
docs/PROGRESS.md
docs/VALIDATION.md
pom.xml
src/main/java/dev/seekos/cli/SeekOsCli.java
src/main/java/dev/seekos/indexing/FilePipeline.java
src/main/java/dev/seekos/indexing/IndexingStats.java
src/main/java/dev/seekos/indexing/IndexingTask.java
src/main/java/dev/seekos/search/FolderScanner.java
src/main/java/dev/seekos/search/TextIndex.java
src/main/java/dev/seekos/search/Tokenizer.java
src/main/java/dev/seekos/storage/FolderRefresh.java
src/main/java/dev/seekos/storage/IndexSchema.java
src/main/java/dev/seekos/storage/IndexStore.java
src/main/java/dev/seekos/storage/SqliteIndexStore.java
src/main/java/dev/seekos/watch/IndexingService.java
```

**Deleted or renamed (0)**

All previous tests, original examples, hidden configuration, CI workflow, wrapper, tools and prior phase design guides are preserved. There is no removal step.
