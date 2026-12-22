# Native distribution guide

The numeric version comes from pom.xml. Maven filters a small resource for About, the launcher uses the same value for diagnostic evidence, and packaging reads the POM for IDs, installer versions and filenames. The proposed tag is `v1.0.0`. No workflow in this project publishes a release.

## Host setup

Use a native **full JDK 21** with jmods, jlink and jpackage, Python 3.10+ and the supplied wrapper. Run from the source root. First use downloads dependencies. Use a fresh folder with no running build. The build performs Maven clean and replaces only its generated target tree. Keep outputs elsewhere before another clean. The default local repository is ~/.m2/repository. For a custom location pass `--repo /path/to/repo` to the Python driver.

### macOS arm64

Install native Temurin 21, Python 3.12 and Xcode command line tools. Use a native Terminal and ensure the output says arm64 and aarch64. If the Temurin installation is in another location, use its 21 Contents/Home path from the first command.

```sh
/usr/libexec/java_home -V
export JAVA_HOME="/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
uname -m
java -XshowSettings:properties -version 2>&1 | grep os.arch
jpackage --version
xcode-select -p
python3 --version
sh packaging/package.sh all --window
open target/image/SeekOS.app
```

Use `image` in place of `all` for only the application and portable tar. On macOS build outside iCloud Drive. The script uses jpackage for SeekOS.app, copies the bundle with ditto, creates a symbolic link to /Applications and builds a compressed DMG with hdiutil. This works without Finder automation. The DMG step checks the volume, attaches it read-only, verifies the Applications link, Info.plist, icon and architecture and detaches it. The bundle identifier is `dev.seekos.desktop`. Verify Finder launch separately.

### Windows x64

Use native Temurin 21 x64, Python 3.12 on PATH, PowerShell and WiX Toolset 3.14.1 with candle.exe and light.exe. The Windows 2025 hosted runner includes WiX 3.14.1.8722. If needed, provision it via `choco install wixtoolset --version=3.14.1.20250415 --yes` from an authorized admin terminal. Alternatively use the official [WiX binaries](https://github.com/wixtoolset/wix3/releases/tag/wix3141rtm) and put their directory first on PATH. The script checks the actual tool versions. Use a short checkout path to leave room for generated WiX files.

```powershell
$env:JAVA_HOME = (Get-Item (Get-Command javac.exe).Source).Directory.Parent.FullName
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
java -version
jpackage --version
python --version
.\packaging\package.ps1 -Target all -Window
& .\target\image\SeekOS\SeekOS.exe
```

Select image, exe or msi for a smaller build. The Windows GUI launcher has no console flag. The installer requests per-user installation, Start menu integration and an optional desktop shortcut. Upgrade code `a705367e-00be-4b57-90c8-9c6735d37356` must stay stable. The setup EXE and MSI are alternatives. Inspect the shortcut and installation location on a clean Windows user account.

### Linux x86_64

On Ubuntu 24.04 with Python 3 and a full JDK 21, install distribution packages for the selected target. The application image comes from jpackage. dpkg-deb 1.22 and rpmbuild 4.18+ wrap the same tested tree with explicit dependency metadata. These recipes use neither maintainer scripts nor privileged build steps. For only the DEB, omit rpm. For Fedora install java-21-openjdk-devel, python3, rpm-build, gtk3, xorg-x11-server-Xvfb, fontconfig, dejavu-sans-fonts and the standard X11 libraries and select rpm.

```sh
sudo apt-get install dpkg-dev rpm xvfb xauth libgtk-3-0t64 libxtst6 libxi6 libxrender1 libgl1 libasound2t64 fonts-dejavu-core
export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
jpackage --version
sh packaging/package.sh all --window
```

On a headless Linux runner use `xvfb-run -a sh packaging/package.sh all --window`. The supported single targets are image, deb and rpm. Inspect the executable in target/image/SeekOS/bin. Native packages include the desktop entry and mint icon. Verify actual dependencies and desktop menu integration on the destination distribution.

## What is staged

1. The standard `clean verify` remains headless. The optional desktop profile adds a thin classifier JAR before shading. The CLI artifact still excludes the desktop. The build reads Maven's resolved production Class-Path from the desktop JAR manifest. This avoids scanning the entire Maven cache or guessing versions.
2. The driver copies regular runtime JARs to target/desktop-input and rewrites only the desktop manifest to remove repository-relative paths. It retains upstream service providers and notices. Three host-specific JavaFX modules go into target/fx-modules. Empty marker JARs are excluded. SQLite JDBC retains its upstream multi-platform JAR and validates the current native entry.
3. jpackage invokes jlink with JDK modules and JavaFX on the module path. The application and ordinary libraries use a flat classpath. java.se covers desktop, JDBC and XML. The additional modules cover extended charsets, locale data, ZIP filesystems, crypto providers, accessibility and optional desktop APIs. This favors runtime coverage over minimum disk size. Inspect target/image before publishing. No profile or sample SQLite database is bundled.
4. The real native executable runs with a temporary working directory and a new Unicode SEEKOS_HOME. The smoke harness removes JAVA_HOME and removes Java from PATH. Its bounded engine test creates the demo, checks native JDBC, counts, ranking, AST queries, PDF rasterization and cache reuse. The optional --window run opens the actual Stage and closes it after initialization. The JavaFX frame and shutdown still require visual checks. A native installer is created only after successful image checks.
5. On macOS and Linux a tar.gz retains permissions and links. Windows uses ZIP. The target/release folder contains only the requested downloads, a sanitized summary and platform-specific SHA-256 manifest. Verify after extraction using `python3 -B packaging/checksums.py target/release` or `python -B packaging/checksums.py target\release`. Preserve the manifest and check log with the artifacts. Delete nothing from an existing user profile.

Run the packaging unit checks with `python3 -B -m unittest discover -s packaging`. Run the independent benchmark audit with `python3 tools/verify_benchmarks.py`. See [validation](VALIDATION.md) for actual results. A comparable build uses the JDK vendor and update listed in the log. File timestamps, native packaging tools and JDK updates can change archive bytes between runs.

## Manual CI and release gate

The [native packages workflow](../.github/workflows/package.yml) is read-only. PRs that change the named build or application paths exercise the three independent jobs. The existing push and PR workflow is unchanged. Once package.yml is on the default branch, select Actions → SeekOS native packages → Run workflow. Select the reviewed branch, run it, and check **Package macos-arm64**, **Package windows-x64** and **Package linux-x86_64**. Open the run summary and download the three successful SeekOS-platform artifacts. Extract each into its own empty folder. Retention is 14 days. One failed host does not cancel the others.

Verify checksums, inspect the log and perform [clean installation, offline launch and removal](INSTALL.md) in disposable systems. Record exact OS, architecture, SHA-256, native tools and results. Review redistribution terms and matching sources. Developer ID signing, hardening, Apple notarization and stapling or Windows Authenticode signing with trusted timestamping require separately authorized credentials and post-signing checksums. A macOS toolchain can add an ad-hoc signature. It does not provide verified publisher identity. No signing credential, automatic publishing or remote release operation is configured.

[Oracle JDK 21 jpackage](https://docs.oracle.com/en/java/javase/21/docs/specs/man/jpackage.html) · [Prerequisites](https://docs.oracle.com/en/java/javase/21/jpackage/packaging-overview.html) · [Runner architectures](https://docs.github.com/en/actions/reference/runners/github-hosted-runners) · [Windows tools](https://github.com/actions/runner-images/blob/main/images/windows/Windows2025-Readme.md)
