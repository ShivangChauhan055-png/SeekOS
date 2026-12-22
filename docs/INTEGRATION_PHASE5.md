# SeekOS Phase 5 · MacBook M1 and IntelliJ integration

Use the existing private repository. The ZIP contains the entire cumulative project. The .gitattributes addition keeps the original font license bytes and binary assets intact. These instructions apply only the delta against the uploaded Phase 4 Updated release. They preserve the existing Git history, IDE settings and local data. All commands below are for you to run. No remote changes were performed.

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
git switch -c feat/phase-5-desktop
```

## 3. Select JDK 21 and verify the download separately

Use the ZIP in Downloads. If Safari expanded it, keep the `work` variable and set `src` to the extracted folder containing `pom.xml` instead of running unzip. Ensure the output identifies Java 21. Check for BUILD SUCCESS before continuing.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
work="$(mktemp -d)"
unzip -q "$HOME/Downloads/SeekOS_Phase5.zip" -d "$work"
src="$work/SeekOS"
(cd "$src" && sh ./mvnw -v && sh ./mvnw clean verify)
```

## 4. Compare the download with your baseline

The table at the end lists every changed path against the supplied Phase 4 Updated ZIP. The following preview uses your local checkout as the baseline. Local-only files may appear. Review differences before copying. Never delete local-only items to mirror the release.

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

### Copy only the Phase 5 changes

Run this block once. It verifies the current branch, clean status, original SHA-256 hashes, path collisions and symlinks before copying. It never deletes files or copies .git, .idea, target or local data. A failed hash can indicate local edits or different line endings. Compare the flagged files with IntelliJ Compare Files, preserve your edits and manually merge the delta listed at the end if your baseline differs. Do not bypass a failed check with a force copy.

```sh
(
  set -eu
  cd "$repo"
  test "$(git branch --show-current)" = feat/phase-5-desktop
  test -z "$(git status --porcelain)"
  test -f "$src/docs/PHASE5.md"
  shasum -a 256 -c - <<'BASE'
ad32a33a15a2914a36f96d3025b1809115202811fb4851d1570c47463e3f7bd5  .gitattributes
1705c74aef5e93d056ab170c85162b7fb069591edccf896f9d46cf3b035aaa3c  README.md
fecc5bf4c2c19d836b7b2fb4b11d0efdf6270bfbc512b8d2d941d688c5836f0f  docs/INTEGRATION.md
44fb044785d8707b8f662c520b3609cfb94b550a2fb57033521eaec51f52a436  docs/PROGRESS.md
868c18affc1c4450c55d47bd7a1722f7f38ded72cd552f3deb88741ba47d16a9  docs/VALIDATION.md
f26e2f01aa415df43b6e36e3369d5f4fbdf88c3be9e9bc12ec8c1d0bb16b1db7  pom.xml
710a4de84af03c470a39958cb4e2502261c048b72da20e6a54056f70b6d0d883  src/main/java/dev/seekos/watch/IndexingService.java
BASE
  cat > "$work/added.txt" <<'ADDED'
docs/DESIGN.md
docs/INTEGRATION_PHASE4.md
docs/PHASE5.md
docs/UI_ARCHITECTURE.md
docs/images/SeekOS_Phase5_Dark.png
docs/images/SeekOS_Phase5_Light.png
src/main/java/dev/seekos/desktop/Controller.java
src/main/java/dev/seekos/desktop/Demo.java
src/main/java/dev/seekos/desktop/Dialogs.java
src/main/java/dev/seekos/desktop/FileAccess.java
src/main/java/dev/seekos/desktop/Highlight.java
src/main/java/dev/seekos/desktop/Latest.java
src/main/java/dev/seekos/desktop/LocalState.java
src/main/java/dev/seekos/desktop/Monitor.java
src/main/java/dev/seekos/desktop/PreviewLoader.java
src/main/java/dev/seekos/desktop/Reader.java
src/main/java/dev/seekos/desktop/Results.java
src/main/java/dev/seekos/desktop/SearchView.java
src/main/java/dev/seekos/desktop/SeekApplication.java
src/main/java/dev/seekos/desktop/Sidebar.java
src/main/java/dev/seekos/desktop/Ui.java
src/main/java/dev/seekos/storage/WorkspaceIndex.java
src/main/resources/desktop/SeekOS.png
src/main/resources/desktop/SeekOS.svg
src/main/resources/desktop/demo/Codeforces/Algorithms/BinarySearch.java
src/main/resources/desktop/demo/Codeforces/Maps/Frequency.java
src/main/resources/desktop/demo/Codeforces/Templates/LowerBound.java
src/main/resources/desktop/demo/Projects/SeekOS/demo/NotesOnly.java
src/main/resources/desktop/demo/Projects/SeekOS/demo/Student.java
src/main/resources/desktop/demo/Projects/SeekOS/src/SearchUtils.java
src/main/resources/desktop/demo/Study notes/DSA/Algorithms.pdf
src/main/resources/desktop/demo/Study notes/Interviews/Interview prep.txt
src/main/resources/desktop/demo/Study notes/Revision/Search patterns.md
src/main/resources/desktop/fonts/dm-mono/DMMono_400Regular.ttf
src/main/resources/desktop/fonts/dm-mono/OFL.txt
src/main/resources/desktop/fonts/inter/Inter_400Regular.ttf
src/main/resources/desktop/fonts/inter/Inter_700Bold.ttf
src/main/resources/desktop/fonts/inter/OFL.txt
src/main/resources/desktop/icons.properties
src/main/resources/desktop/seekos.css
src/test/java/dev/seekos/desktop/DesktopMonitorTest.java
src/test/java/dev/seekos/desktop/DesktopPackagingIT.java
src/test/java/dev/seekos/desktop/DesktopPreviewTest.java
src/test/java/dev/seekos/desktop/DesktopStateTest.java
src/test/java/dev/seekos/desktop/WorkspaceTest.java
ADDED
  cat > "$work/modified.txt" <<'MODIFIED'
.gitattributes
README.md
docs/INTEGRATION.md
docs/PROGRESS.md
docs/VALIDATION.md
pom.xml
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

## 5. Reload IntelliJ and verify

Keep your existing project open. Use File → Project Structure → Project SDK → Temurin 21. Under Settings → Build Tools → Maven choose the wrapper. Select JDK 21 for the importer and runner. Use Reload All Maven Projects. Maven resolves OpenJFX and RichTextFX. Use a native arm64 JDK on M1 and keep the same terminal session.

```sh
cd "$repo"
java -version
sh ./mvnw -v
sh ./mvnw clean verify
db="$work/demo.sqlite"
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar index demo --db "$db"
java -jar target/seekos.jar search "uses:HashMap calls:getOrDefault" --db "$db"
java -jar target/seekos.jar search "deadlock type:pdf" --db "$db"
```

Expect 94 Surefire and 7 Failsafe passes. The CLI examples return Algorithms.txt line 1, five new demo documents, Student.java lines 6 and 14 and CS-Notes.pdf pages 1 and 4. Phase 5 keeps the Phase 4 schema and CLI. Use a separate GUI profile for the first run.

## 6. Launch the real desktop and test it

```sh
export SEEKOS_HOME="$work/desktop"
mkdir -p "$work/Live Test"
printf 'live="%s"\n' "$work/Live Test"
sh ./mvnw javafx:run
```

The command keeps this terminal busy until you close the window. Copy the printed live assignment to a second terminal. The wrapper downloads its dependencies during initial setup. No JavaFX SDK path is needed.

- [ ] First launch has an empty library. Choose Try demo, wait for Watching 3 folders and confirm nine files with a blank query.
- [ ] Search `binary search`. Expect six results with Java 3, PDF 1, Notes 2. Select BinarySearch.java at line 3. Check indentation, highlights, both scroll directions where needed, copy selection and complete source. Press Enter and Esc. Double-click another result.
- [ ] Compare `getOrDefault` with `calls:getOrDefault` and `method:getOrDefault`. NotesOnly.java has a string and a declaration. Only Frequency.java and Student.java contain real calls. Try `uses:HashMap calls:getOrDefault` and `calls:`. Type rapidly and check that the final query wins.
- [ ] Select Algorithms.pdf page 2. Change pages, zoom, reset Fit and copy text. Search `deadlock type:pdf` for page 3. `deadlock binary type:pdf` has no same-page match. Try Markdown, TXT and a fenced code section.
- [ ] Test all category tabs, folder filtering, reset and Show results. Try all sort options. Open Search syntax and pick an example. Hover long names for their path. Right-click a result to copy its path, reveal, refresh or open externally. Grant OS permissions only to folders you want indexed.
- [ ] Check ⌘ K, ⌘ B, ⌘ Shift L, arrows, Enter and Esc. Drag the divider, resize below 800 px, return from the full reader, maximize and restore. Check Shortcuts, Settings, About and Local database.
- [ ] Star two files, open both, clear the query and inspect Starred and Recent. Unstar one. Choose light mode and change the window bounds. Close the app, wait for Maven to finish and repeat `sh ./mvnw javafx:run` in the same terminal. Verify saved roots, theme, stars, history and dimensions.
- [ ] Disable search history, run a query and confirm that it was not added. Clear searches and recent files separately. Restart to verify persistence. Enable history again if desired.

### Isolated watcher walkthrough

In the GUI, add the printed Live Test folder via the plus button. Review the path and confirm. Try adding it again and adding a child folder to check overlap protection. Leave the query `liveprobe` active. In terminal 2, paste the earlier printed `live=...` assignment. Use only that empty temporary folder.

```sh
test -n "$live" && test -d "$live" && printf 'liveprobe one\n' > "$live/Note.txt"
```

Wait for one result. Pause in the bottom bar. Run the next block. Search `secondprobe`. It should stay absent until you resume or manually refresh.

```sh
test -f "$live/Note.txt" && printf 'secondprobe two\n' > "$live/Note.txt"
```

Resume. Check the new hit. Star it, then rename the disposable file. Wait for the new filename and check that the old star is gone.

```sh
test -f "$live/Note.txt" && mv "$live/Note.txt" "$live/Renamed.txt"
```

Move the file outside the watched root to simulate a deletion. The result should disappear.

```sh
test -f "$live/Renamed.txt" && mv "$live/Renamed.txt" "$live/../retained.txt"
```

Move it back, refresh the folder and confirm that the query returns it again.

```sh
test -f "$live/../retained.txt" && mv "$live/../retained.txt" "$live/Renamed.txt"
```

Use Manage folders to inspect the path. Try Cancel first, then confirm removal. Check `ls "$live"` to verify that the file is still present. Close the app in terminal 1. For regular use run `unset SEEKOS_HOME` in that terminal before launching again. You can run the CLI watcher on a separate database with `java -jar target/seekos.jar watch "$work/Live Test" --db "$work/watch.sqlite" --threads 4 --queue-size 100 --debounce-ms 400`. Stop it with Ctrl+C.

## 7. Review and commit only the release delta

Run this in terminal 1. Review the staged files and the diff before committing. The path list came from step 4. Confirm that no database, personal file or build output is staged. Resolve unexpected changes first.

```sh
cd "$repo"
git status --short
git diff --stat
git add --pathspec-from-file="$work/changes.txt"
git diff --cached --stat
git diff --cached --check
git diff --cached
```

Use the following professional commit message. The push and PR steps are for the repository owner to run after review.

```sh
git commit -m "feat(desktop): add offline JavaFX search, live indexing and document previews"
git push -u origin feat/phase-5-desktop
```

## 8. Open and verify the pull request

Use your existing private repository. On GitHub choose Compare & pull request, base `main`, compare `feat/phase-5-desktop`. Use the title and body from this optional authenticated GitHub CLI equivalent. Update the test evidence to reflect your local run.

```sh
gh pr create --base main --head feat/phase-5-desktop \
  --title "Add the SeekOS JavaFX desktop client and offline document readers" \
  --body "$(cat <<'PR'
## Summary
- Connect the JavaFX desktop to the existing search engine, SQLite schema and watcher.
- Add folder management, live filters, Java and PDF readers, local preferences and both themes.
- Preserve CLI packaging, the Windows UTF-8 fix and existing CI checks.

## Verification
- Linux release validation passed 101 tests, including all 76 baseline tests.
- Desktop and CLI checks are documented in docs/VALIDATION.md.
- Review screenshots in docs/images and complete native desktop checks before release.
PR
)"
gh pr checks --watch
```

Inspect the Actions tab for all three jobs on the latest commit. Wait for green Windows, macOS and Ubuntu results plus required approvals. If a check fails, fix the same branch and rerun it. After successful review use Squash and merge on GitHub, then update your checkout.

```sh
git switch main
git pull --ff-only origin main
git status --short --branch
```

## 9. Exact file manifest

Compared with `SeekOS_Phase4_Updated.zip`, the release contains 110 files. The following paths match the copy manifest. The Phase 4 handoff is preserved as an additional historical copy. No original path was removed or renamed.

### Modified files (7)

```text
.gitattributes
README.md
docs/INTEGRATION.md
docs/PROGRESS.md
docs/VALIDATION.md
pom.xml
src/main/java/dev/seekos/watch/IndexingService.java
```

### New files (45)

```text
docs/DESIGN.md
docs/INTEGRATION_PHASE4.md
docs/PHASE5.md
docs/UI_ARCHITECTURE.md
docs/images/SeekOS_Phase5_Dark.png
docs/images/SeekOS_Phase5_Light.png
src/main/java/dev/seekos/desktop/Controller.java
src/main/java/dev/seekos/desktop/Demo.java
src/main/java/dev/seekos/desktop/Dialogs.java
src/main/java/dev/seekos/desktop/FileAccess.java
src/main/java/dev/seekos/desktop/Highlight.java
src/main/java/dev/seekos/desktop/Latest.java
src/main/java/dev/seekos/desktop/LocalState.java
src/main/java/dev/seekos/desktop/Monitor.java
src/main/java/dev/seekos/desktop/PreviewLoader.java
src/main/java/dev/seekos/desktop/Reader.java
src/main/java/dev/seekos/desktop/Results.java
src/main/java/dev/seekos/desktop/SearchView.java
src/main/java/dev/seekos/desktop/SeekApplication.java
src/main/java/dev/seekos/desktop/Sidebar.java
src/main/java/dev/seekos/desktop/Ui.java
src/main/java/dev/seekos/storage/WorkspaceIndex.java
src/main/resources/desktop/SeekOS.png
src/main/resources/desktop/SeekOS.svg
src/main/resources/desktop/demo/Codeforces/Algorithms/BinarySearch.java
src/main/resources/desktop/demo/Codeforces/Maps/Frequency.java
src/main/resources/desktop/demo/Codeforces/Templates/LowerBound.java
src/main/resources/desktop/demo/Projects/SeekOS/demo/NotesOnly.java
src/main/resources/desktop/demo/Projects/SeekOS/demo/Student.java
src/main/resources/desktop/demo/Projects/SeekOS/src/SearchUtils.java
src/main/resources/desktop/demo/Study notes/DSA/Algorithms.pdf
src/main/resources/desktop/demo/Study notes/Interviews/Interview prep.txt
src/main/resources/desktop/demo/Study notes/Revision/Search patterns.md
src/main/resources/desktop/fonts/dm-mono/DMMono_400Regular.ttf
src/main/resources/desktop/fonts/dm-mono/OFL.txt
src/main/resources/desktop/fonts/inter/Inter_400Regular.ttf
src/main/resources/desktop/fonts/inter/Inter_700Bold.ttf
src/main/resources/desktop/fonts/inter/OFL.txt
src/main/resources/desktop/icons.properties
src/main/resources/desktop/seekos.css
src/test/java/dev/seekos/desktop/DesktopMonitorTest.java
src/test/java/dev/seekos/desktop/DesktopPackagingIT.java
src/test/java/dev/seekos/desktop/DesktopPreviewTest.java
src/test/java/dev/seekos/desktop/DesktopStateTest.java
src/test/java/dev/seekos/desktop/WorkspaceTest.java
```

### Deleted or renamed files (0)

None. No deletion command is necessary.
